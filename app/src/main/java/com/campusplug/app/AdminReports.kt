package com.campusplug.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch

@Composable
fun ReportsTab(db: FirebaseFirestore) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var reports by remember { mutableStateOf(emptyList<ReportItem>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var banTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var banReason by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        val reg = db.collection("reports")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(300)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                reports = snap?.documents.orEmpty().map { it.toReport() }
            }
        onDispose { reg.remove() }
    }

    val groups = reports
        .filter { it.status != "resolved" && it.sellerId.isNotBlank() }
        .groupBy { it.sellerId }
        .entries
        .sortedByDescending { it.value.size }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                if (groups.size == 1) "1 account has open reports" else "${groups.size} accounts have open reports",
                color = TextSecondary,
                fontSize = 13.sp
            )
        }
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        if (groups.isEmpty()) {
            item { EmptyNote("✅", "No open reports", "When someone reports a listing it shows up here, grouped by seller.") }
        }
        items(groups, key = { it.key }) { g ->
            ReportGroupCard(
                sellerId = g.key,
                items = g.value,
                onBan = { id, name ->
                    banReason = g.value.first().reason
                    banTarget = id to name
                },
                onResolveAll = {
                    scope.launch {
                        try {
                            resolveReports(db, g.value.map { it.id })
                            toast(context, "Reports dismissed")
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Couldn't update.")
                        }
                    }
                },
                onResolve = { r ->
                    scope.launch {
                        try { resolveReports(db, listOf(r.id)) } catch (e: Exception) { toast(context, e.message ?: "Couldn't update.") }
                    }
                },
                onRemoveListing = { r ->
                    scope.launch {
                        try {
                            adminSetStatus(db, r.listingId, "removed")
                            resolveReports(db, listOf(r.id))
                            toast(context, "Listing removed")
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Couldn't remove it.")
                        }
                    }
                }
            )
        }
    }

    val target = banTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { banTarget = null },
            confirmButton = {
                TextButton(onClick = {
                    banTarget = null
                    scope.launch {
                        try {
                            banAccount(db, target.first, target.second, banReason.ifBlank { "Reported by users" })
                            toast(context, "${target.second} is banned")
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Couldn't ban the account.")
                        }
                    }
                }) { Text("Ban account", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { banTarget = null }) { Text("Cancel") } },
            title = { Text("Ban ${target.second}?") },
            text = {
                Column {
                    Text("Their listings are removed and they can no longer post or message. You can undo this from the Banned tab.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = banReason,
                        onValueChange = { banReason = it },
                        label = { Text("Reason") },
                        singleLine = true,
                        colors = fieldColors()
                    )
                }
            },
            containerColor = Surface1
        )
    }
}

@Composable
private fun ReportGroupCard(
    sellerId: String,
    items: List<ReportItem>,
    onBan: (String, String) -> Unit,
    onResolveAll: () -> Unit,
    onResolve: (ReportItem) -> Unit,
    onRemoveListing: (ReportItem) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val name = items.firstNotNullOfOrNull { r -> r.sellerName.takeIf { it.isNotBlank() } }
        ?: "Account ${sellerId.take(6)}"

    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(name, 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (items.size == 1) "1 report" else "${items.size} reports") + ", latest: " + items.first().reason,
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(if (open) "Hide" else "Details", color = Purple, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        if (open) {
            Spacer(Modifier.height(10.dp))
            items.forEach { r ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Surface2)
                        .padding(10.dp)
                ) {
                    Text(r.listingTitle.ifBlank { "Listing" }, fontWeight = FontWeight.SemiBold, color = TextPrimary, fontSize = 13.sp)
                    Text(r.reason + ", " + timeAgo(r.createdAt), fontSize = 12.sp, color = TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AdminPill("Remove listing", { onRemoveListing(r) }, color = Danger)
                        AdminPill("Dismiss", { onResolve(r) })
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdminPill("Ban account", { onBan(sellerId, name) }, filled = true, color = Danger)
            AdminPill("Dismiss all", onResolveAll)
        }
    }
}

// ---------- Banned ----------
