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
private fun RowScope.StatCard(label: String, value: String, hint: String = "") {
    Column(Modifier.weight(1f).card(RoundedCornerShape(20.dp)).padding(14.dp)) {
        Text(value, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
        if (hint.isNotBlank()) Text(hint, fontSize = 11.sp, color = TextSecondary)
    }
}

@Composable
fun StatsTab(db: FirebaseFirestore) {
    var counts by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        error = null
        try {
            val now = System.currentTimeMillis()
            fun ago(days: Int) = Timestamp(java.util.Date(now - days * 86_400_000L))
            val users = db.collection("users")
            val listings = db.collection("listings")
            val out = linkedMapOf<String, Long>()
            out["total"] = users.count().get(AggregateSource.SERVER).awaitTask().count
            out["new7"] = users.whereGreaterThan("joinedAt", ago(7)).count().get(AggregateSource.SERVER).awaitTask().count
            out["day"] = users.whereGreaterThan("lastActive", ago(1)).count().get(AggregateSource.SERVER).awaitTask().count
            out["week"] = users.whereGreaterThan("lastActive", ago(7)).count().get(AggregateSource.SERVER).awaitTask().count
            out["month"] = users.whereGreaterThan("lastActive", ago(30)).count().get(AggregateSource.SERVER).awaitTask().count
            out["verified"] = db.collection("verifiedUsers").count().get(AggregateSource.SERVER).awaitTask().count
            out["live"] = listings.whereEqualTo("status", "active").count().get(AggregateSource.SERVER).awaitTask().count
            out["sold"] = listings.whereEqualTo("status", "sold").count().get(AggregateSource.SERVER).awaitTask().count
            out["free"] = listings.whereEqualTo("dealType", "free").whereEqualTo("status", "active").count().get(AggregateSource.SERVER).awaitTask().count
            out["swap"] = listings.whereEqualTo("dealType", "swap").whereEqualTo("status", "active").count().get(AggregateSource.SERVER).awaitTask().count
            counts = out
        } catch (e: Exception) {
            error = e.message ?: "Couldn't load the numbers."
        }
        loading = false
    }

    fun v(key: String): String =
        counts[key]?.let { "%,d".format(it) } ?: if (loading) "..." else "-"
    fun pctOfTotal(key: String): String {
        val t = counts["total"] ?: 0L
        val n = counts[key] ?: return ""
        return if (t > 0L) "${n * 100 / t}% of users" else ""
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        item { Text("Users", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Total users", v("total"))
                StatCard("New this week", v("new7"))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Active today", v("day"), pctOfTotal("day"))
                StatCard("Active 7 days", v("week"), pctOfTotal("week"))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Active 30 days", v("month"), pctOfTotal("month"))
                StatCard("Verified students", v("verified"))
            }
        }
        item { Text("Marketplace", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Live listings", v("live"))
                StatCard("Sold listings", v("sold"))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("Free listings", v("free"))
                StatCard("Swap listings", v("swap"))
            }
        }
        item {
            Text(
                "Active means the person opened the app. Numbers for active and new users build up as people update to this version. Total users counts people who finished setup (picked a campus).",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = TextSecondary
            )
        }
        item { Row { AdminPill("Refresh", { reload += 1 }, filled = true, color = Purple) } }
    }
}


// ---------- Users (who is in the app right now) ----------
