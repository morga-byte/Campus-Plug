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

data class SeenUser(val uid: String, val name: String, val campus: String, val lastSeen: Long)

@Composable
private fun SeenRow(u: SeenUser, now: Long, online: Boolean, verified: Boolean) {
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(u.name, 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(u.name, modifier = Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (verified) VerifiedMark(markSize = 15.dp)
            }
            if (u.campus.isNotBlank()) {
                Text(u.campus, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (online) {
            Text("● online", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF16A34A))
        } else {
            Text(timeAgo(u.lastSeen).lowercase(), fontSize = 12.sp, color = TextSecondary)
        }
    }
}

@Composable
fun UsersTab(db: FirebaseFirestore) {
    var users by remember { mutableStateOf(emptyList<SeenUser>()) }
    var everyone by remember { mutableStateOf<List<SeenUser>?>(null) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val verifiedIds = LocalVerified.current

    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            now = System.currentTimeMillis()
        }
    }
    DisposableEffect(Unit) {
        val cutoff = Timestamp(java.util.Date(System.currentTimeMillis() - 86_400_000L))
        val reg = db.collection("users")
            .whereGreaterThan("lastSeen", cutoff)
            .orderBy("lastSeen", Query.Direction.DESCENDING)
            .limit(200)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                users = snap?.documents.orEmpty().map {
                    SeenUser(
                        it.id,
                        it.getString("name") ?: "Student",
                        it.getString("campus") ?: it.getString("university") ?: "",
                        it.safeMillis("lastSeen")
                    )
                }
            }
        onDispose { reg.remove() }
    }
    // Loaded once, the first time you type in the search box.
    LaunchedEffect(query.isNotBlank()) {
        if (query.isNotBlank() && everyone == null) {
            try {
                val snap = db.collection("users").limit(500).get().awaitTask()
                everyone = snap.documents.map {
                    SeenUser(
                        it.id,
                        it.getString("name") ?: "",
                        it.getString("university") ?: it.getString("campus") ?: "",
                        it.safeMillis("lastSeen")
                    )
                }
            } catch (e: Exception) {
                error = e.message ?: "Couldn't load users."
            }
        }
    }

    val q = query.trim().lowercase()
    val results = if (q.isBlank()) emptyList() else (everyone ?: emptyList())
        .filter { it.name.lowercase().contains(q) || it.uid.lowercase().startsWith(q) }
        .take(20)
    val online = users.filter { now - it.lastSeen <= 300_000L }
    val earlier = users.filter { now - it.lastSeen > 300_000L }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search a student by name") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        if (q.isNotBlank()) {
            item {
                Text(
                    if (everyone == null) "Searching..." else "${results.size} found",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
            items(results, key = { "s" + it.uid }) { u -> UserCard(u, db, u.uid in verifiedIds) }
            item {
                Text(
                    "Search covers the first 500 users, and people appear once they have opened the updated app.",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        } else {
            item { Text("Online now (${online.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
            item { Text("Seen in the app within the last 5 minutes.", fontSize = 12.sp, color = TextSecondary) }
            if (online.isEmpty()) {
                item { EmptyNote("😴", "Nobody online", "People show up here while the app is open.") }
            }
            items(online, key = { "o" + it.uid }) { u -> SeenRow(u, now, true, u.uid in verifiedIds) }

            item { Text("Earlier today (${earlier.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
            items(earlier, key = { "e" + it.uid }) { u -> SeenRow(u, now, false, u.uid in verifiedIds) }
        }
    }
}

@Composable
private fun UserCard(u: SeenUser, db: FirebaseFirestore, verified: Boolean) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val isSelf = u.uid == com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
    var open by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var banned by remember { mutableStateOf(false) }
    var confirmBan by remember { mutableStateOf(false) }
    val name = u.name.ifBlank { "Student" }

    LaunchedEffect(open) {
        if (open) {
            try {
                val listings = db.collection("listings").whereEqualTo("sellerId", u.uid).get().awaitTask()
                val live = listings.documents.count { it.getString("status") == "active" }
                val sold = listings.documents.count { it.getString("status") == "sold" }
                val ratings = db.collection("ratings").whereEqualTo("sellerId", u.uid).limit(100).get().awaitTask()
                val stars = ratings.documents.mapNotNull { it.getLong("stars") }
                val reports = db.collection("reports").whereEqualTo("sellerId", u.uid).get().awaitTask()
                banned = db.collection("bannedUsers").document(u.uid).get().awaitTask().exists()
                val ratingText = if (stars.isEmpty()) {
                    "No ratings yet"
                } else {
                    "Rating " + String.format(java.util.Locale.US, "%.1f", stars.sum().toDouble() / stars.size) + " from " + stars.size
                }
                info = "$live live and $sold sold listings\n$ratingText\n${reports.size()} report(s) against them"
            } catch (e: Exception) {
                info = e.message ?: "Couldn't load details."
            }
        }
    }

    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(12.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(name, 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(name, modifier = Modifier.weight(1f, fill = false), fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (verified) VerifiedMark(markSize = 15.dp)
                }
                Text(
                    (if (u.campus.isNotBlank()) u.campus + " - " else "") + (if (u.lastSeen > 0L) "seen " + timeAgo(u.lastSeen).lowercase() else "not seen yet"),
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(if (open) "▴" else "▾", color = TextSecondary, fontSize = 16.sp)
        }
        if (open) {
            Spacer(Modifier.height(10.dp))
            Text(info ?: "Loading...", fontSize = 13.sp, lineHeight = 19.sp, color = TextPrimary)
            if (banned) Text("This account is banned.", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Danger)
            if (!isSelf) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (verified) {
                        AdminPill("Remove badge", {
                            scope.launch {
                                try {
                                    revokeVerification(db, u.uid)
                                    toast(context, "Badge removed")
                                } catch (e: Exception) {
                                    toast(context, e.message ?: "Couldn't remove it.")
                                }
                            }
                        })
                    } else {
                        AdminPill("Verify", {
                            scope.launch {
                                try {
                                    approveVerification(db, u.uid, name)
                                    toast(context, "$name is verified")
                                } catch (e: Exception) {
                                    toast(context, e.message ?: "Couldn't verify.")
                                }
                            }
                        }, filled = true, color = Purple)
                    }
                    if (banned) {
                        AdminPill("Unban", {
                            scope.launch {
                                try {
                                    unbanAccount(db, u.uid)
                                    banned = false
                                    toast(context, "$name unbanned")
                                } catch (e: Exception) {
                                    toast(context, e.message ?: "Couldn't unban.")
                                }
                            }
                        })
                    } else {
                        AdminPill(if (confirmBan) "Tap again to ban" else "Ban", {
                            if (!confirmBan) {
                                confirmBan = true
                            } else {
                                scope.launch {
                                    try {
                                        banAccount(db, u.uid, name, "Banned by admin")
                                        banned = true
                                        confirmBan = false
                                        toast(context, "$name banned")
                                    } catch (e: Exception) {
                                        toast(context, e.message ?: "Couldn't ban.")
                                    }
                                }
                            }
                        }, color = Danger)
                    }
                }
            }
        }
    }
}

// ---------- Campuses (how each campus is doing) ----------
