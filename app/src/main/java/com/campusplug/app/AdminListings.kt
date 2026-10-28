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
fun BannedTab(db: FirebaseFirestore) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var banned by remember { mutableStateOf(emptyList<BannedUser>()) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val reg = db.collection("bannedUsers").addSnapshotListener { snap, e ->
            if (e != null) {
                error = e.message
                return@addSnapshotListener
            }
            banned = snap?.documents.orEmpty()
                .map { BannedUser(it.id, it.getString("name") ?: "Account", it.getString("reason") ?: "", it.safeMillis("bannedAt")) }
                .sortedByDescending { it.bannedAt }
        }
        onDispose { reg.remove() }
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        if (banned.isEmpty()) {
            item { EmptyNote("🙂", "Nobody is banned", "Banned accounts appear here so you can undo a ban.") }
        }
        items(banned, key = { it.id }) { b ->
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(b.name, 42.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(b.name, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(b.reason.ifBlank { "No reason saved" }, fontSize = 12.sp, color = TextSecondary, maxLines = 2)
                    Text("Banned " + timeAgo(b.bannedAt).lowercase(), fontSize = 11.sp, color = TextSecondary)
                }
                AdminPill("Unban", {
                    scope.launch {
                        try {
                            unbanAccount(db, b.id)
                            toast(context, "${b.name} is unbanned")
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Couldn't unban.")
                        }
                    }
                })
            }
        }
    }
}

// ---------- Listings (feature / remove) ----------

@Composable
fun ListingsTab(db: FirebaseFirestore) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var listings by remember { mutableStateOf(emptyList<Listing>()) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(0) } // 0 all, 1 free, 2 swap, 3 featured, 4 removed
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val reg = db.collection("listings")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                listings = snap?.documents.orEmpty().map { it.toListing() }
            }
        onDispose { reg.remove() }
    }

    val shown = listings.filter {
        (query.isBlank() || it.title.contains(query, ignoreCase = true) || it.sellerName.contains(query, ignoreCase = true)) &&
            when (filter) {
                1 -> it.isFree
                2 -> it.isSwap
                3 -> it.isFeatured
                4 -> it.status == "removed"
                else -> true
            }
    }

    fun run(block: suspend () -> Unit, done: String) {
        scope.launch {
            try {
                block()
                toast(context, done)
            } catch (e: Exception) {
                toast(context, e.message ?: "Couldn't update.")
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search by title or seller") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors()
            )
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("All", filter == 0) { filter = 0 }
                Chip("Free", filter == 1) { filter = 1 }
                Chip("Swap", filter == 2) { filter = 2 }
                Chip("Featured", filter == 3) { filter = 3 }
                Chip("Removed", filter == 4) { filter = 4 }
            }
        }
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        items(shown, key = { it.id }) { l ->
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ListingImage(l, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Surface2), 22.sp, 200, 200)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.title, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            l.priceText() + (if (l.isSwap && l.swapFor.isNotBlank()) " for " + l.swapFor else ""),
                            fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            l.sellerName + ", " + l.status + if (l.isFeatured) ", featured" else "",
                            fontSize = 11.sp,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdminPill("Feature 7 days", { run({ adminFeature(db, l.id, 7) }, "Featured for 7 days") })
                    AdminPill("Feature 30 days", { run({ adminFeature(db, l.id, 30) }, "Featured for 30 days") })
                    if (l.isFeatured) AdminPill("Unfeature", { run({ adminUnfeature(db, l.id) }, "Removed from featured") })
                    if (l.status == "removed") {
                        AdminPill("Restore", { run({ adminSetStatus(db, l.id, "active") }, "Listing restored") })
                    } else {
                        AdminPill("Remove", { run({ adminSetStatus(db, l.id, "removed") }, "Listing removed") }, color = Danger)
                    }
                }
            }
        }
    }
}

// ---------- Brand deals ----------
