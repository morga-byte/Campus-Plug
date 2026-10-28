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

data class CampusRow(val name: String, val users: Int, val active7: Int, val live: Int)

@Composable
private fun NumCell(text: String, bold: Boolean = false) {
    Box(Modifier.width(50.dp), contentAlignment = Alignment.CenterEnd) {
        Text(text, fontSize = 13.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = TextPrimary)
    }
}

@Composable
fun CampusesTab(db: FirebaseFirestore) {
    var rows by remember { mutableStateOf(emptyList<CampusRow>()) }
    var totals by remember { mutableStateOf(Triple(0, 0, 0)) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            val weekAgo = System.currentTimeMillis() - 7 * 86_400_000L
            val users = db.collection("users").limit(1000).get().awaitTask()
            val listings = db.collection("listings").whereEqualTo("status", "active").limit(1000).get().awaitTask()
            val userCount = HashMap<String, Int>()
            val activeCount = HashMap<String, Int>()
            val liveCount = HashMap<String, Int>()
            for (d in users.documents) {
                val c = (d.getString("university") ?: d.getString("campus") ?: "").ifBlank { "(no campus yet)" }
                userCount[c] = (userCount[c] ?: 0) + 1
                val seen = maxOf(d.safeMillis("lastSeen"), d.safeMillis("lastActive"))
                if (seen >= weekAgo) activeCount[c] = (activeCount[c] ?: 0) + 1
            }
            for (d in listings.documents) {
                val c = (d.getString("sellerUniversityId") ?: "").ifBlank { "(unknown)" }
                liveCount[c] = (liveCount[c] ?: 0) + 1
            }
            val names = (userCount.keys + liveCount.keys).toSet()
            val built = names.map { CampusRow(it, userCount[it] ?: 0, activeCount[it] ?: 0, liveCount[it] ?: 0) }
                .sortedWith(compareByDescending<CampusRow> { it.users }.thenByDescending { it.live }.thenBy { it.name })
            rows = built
            totals = Triple(users.size(), built.sumOf { it.active7 }, listings.size())
        } catch (e: Exception) {
            error = e.message ?: "Couldn't load the campuses."
        }
        loading = false
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Campus", Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                NumCell("Users", true)
                NumCell("7 days", true)
                NumCell("Live", true)
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp), 0.9f).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (loading) "All campuses (loading...)" else "All campuses", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                NumCell(totals.first.toString(), true)
                NumCell(totals.second.toString(), true)
                NumCell(totals.third.toString(), true)
            }
        }
        if (!loading && rows.isEmpty()) {
            item { EmptyNote("🏫", "No data yet", "Campuses appear here once people sign up and post.") }
        }
        items(rows, key = { it.name }) { r ->
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp), 0.72f).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(r.name, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                NumCell(r.users.toString())
                NumCell(r.active7.toString())
                NumCell(r.live.toString())
            }
        }
        item {
            Text(
                "Users = people who picked this campus. 7 days = opened the app in the last week (updated app only). Live = active listings. Counts the first 1,000 users and 1,000 live listings.",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = TextSecondary
            )
        }
        item { Row { AdminPill("Refresh", { reload += 1 }, filled = true, color = Purple) } }
    }
}

// ---------- Deletions (photos left to clean up after an account is deleted) ----------
