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

// ---------- Data ----------

data class ReportItem(
    val id: String,
    val listingId: String,
    val listingTitle: String,
    val sellerId: String,
    val sellerName: String,
    val reporterId: String,
    val reason: String,
    val status: String,
    val createdAt: Long
)

data class BrandDeal(
    val id: String,
    val brand: String,
    val title: String,
    val sub: String,
    val big: String,
    val button: String,
    val linkUrl: String,
    val imageUrl: String,
    val campus: String,
    val active: Boolean,
    val expiresAt: Long,
    val createdAt: Long
)

data class BannedUser(val id: String, val name: String, val reason: String, val bannedAt: Long)

fun DocumentSnapshot.safeMillis(field: String): Long = try { millis(field) } catch (e: Exception) { 0L }

fun DocumentSnapshot.toReport() = ReportItem(
    id = id,
    listingId = getString("listingId") ?: "",
    listingTitle = getString("listingTitle") ?: "",
    sellerId = getString("sellerId") ?: "",
    sellerName = getString("sellerName") ?: "",
    reporterId = getString("reporterId") ?: "",
    reason = getString("reason") ?: "",
    status = getString("status") ?: "open",
    createdAt = safeMillis("createdAt")
)

fun DocumentSnapshot.toDeal() = BrandDeal(
    id = id,
    brand = getString("brand") ?: "",
    title = getString("title") ?: "",
    sub = getString("sub") ?: "",
    big = getString("big") ?: "",
    button = getString("button") ?: "View deal",
    linkUrl = getString("linkUrl") ?: "",
    imageUrl = getString("imageUrl") ?: "",
    campus = getString("campus") ?: "ALL",
    active = getBoolean("active") ?: false,
    expiresAt = safeMillis("expiresAt"),
    createdAt = safeMillis("createdAt")
)

fun isAdminUser(user: FirebaseUser?): Boolean =
    user?.isEmailVerified == true && user.email.equals(CONTACT_EMAIL, ignoreCase = true)

fun openLink(context: Context, url: String) {
    if (!url.trim().startsWith("https://")) {
        Toast.makeText(context, "That link isn't allowed.", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(context, "Couldn't open the link.", Toast.LENGTH_SHORT).show()
    }
}

/** True while this account is on the ban list. */
@Composable
fun rememberBanned(uid: String): Boolean {
    val db = remember { FirebaseFirestore.getInstance() }
    var banned by remember(uid) { mutableStateOf(false) }
    DisposableEffect(uid) {
        val reg = db.collection("bannedUsers").document(uid).addSnapshotListener { snap, e ->
            if (e != null) return@addSnapshotListener
            banned = snap?.exists() == true
        }
        onDispose { reg.remove() }
    }
    return banned
}

@Composable
fun BannedScreen(onSignOut: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize().glassBackdrop(), color = Color.Transparent) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("🚫", fontSize = 56.sp)
            Spacer(Modifier.height(16.dp))
            Text("Account suspended", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text(
                "This account was suspended for breaking Campus Plug's rules. If you think this is a mistake, email $SUPPORT_EMAIL.",
                color = TextSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            PrimaryButton("Log out", onSignOut, Modifier.fillMaxWidth())
        }
    }
}

// ---------- Admin actions ----------

suspend fun banAccount(db: FirebaseFirestore, uid: String, name: String, reason: String) {
    db.collection("bannedUsers").document(uid).set(
        hashMapOf<String, Any>(
            "name" to name,
            "reason" to reason,
            "bannedAt" to FieldValue.serverTimestamp()
        )
    ).awaitTask()
    val listings = db.collection("listings").whereEqualTo("sellerId", uid).get().awaitTask()
    for (d in listings.documents) {
        if (d.getString("status") != "sold") {
            d.reference.update(mapOf("status" to "removed", "removedBy" to "ban")).awaitTask()
        }
    }
    val reports = db.collection("reports").whereEqualTo("sellerId", uid).get().awaitTask()
    for (r in reports.documents) r.reference.update("status", "resolved").awaitTask()
}

suspend fun unbanAccount(db: FirebaseFirestore, uid: String) {
    db.collection("bannedUsers").document(uid).delete().awaitTask()
    val listings = db.collection("listings").whereEqualTo("sellerId", uid).get().awaitTask()
    for (d in listings.documents) {
        if (d.getString("status") == "removed" && d.getString("removedBy") == "ban") {
            d.reference.update(mapOf("status" to "active", "removedBy" to FieldValue.delete())).awaitTask()
        }
    }
}

suspend fun resolveReports(db: FirebaseFirestore, ids: List<String>) {
    for (id in ids) db.collection("reports").document(id).update("status", "resolved").awaitTask()
}

suspend fun adminSetStatus(db: FirebaseFirestore, listingId: String, status: String) {
    db.collection("listings").document(listingId).update("status", status).awaitTask()
}

suspend fun adminFeature(db: FirebaseFirestore, listingId: String, days: Int) {
    val now = System.currentTimeMillis()
    val until = Timestamp(java.util.Date(now + days * 86_400_000L))
    val ref = db.collection("listings").document(listingId)
    try {
        // featuredAt puts the newest featured listing first on Home.
        ref.update(mapOf("featured" to true, "featuredUntil" to until, "featuredAt" to Timestamp(java.util.Date(now)))).awaitTask()
    } catch (e: Exception) {
        ref.update(mapOf("featured" to true, "featuredUntil" to until)).awaitTask()
    }
}

suspend fun adminUnfeature(db: FirebaseFirestore, listingId: String) {
    db.collection("listings").document(listingId)
        .update(mapOf("featured" to false, "featuredUntil" to 0)).awaitTask()
}

fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

// ---------- Screen ----------

@Composable
fun AdminScreen(user: FirebaseUser, campus: String, onBack: () -> Unit) {
    if (!isAdminUser(user)) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Not allowed", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Back", onBack, Modifier.fillMaxWidth())
        }
        return
    }

    val db = remember { FirebaseFirestore.getInstance() }
    var tab by remember { mutableStateOf(-1) }
    val counts = rememberAdminCounts(db)
    BackHandler(enabled = tab >= 0) { tab = -1 }

    Column(Modifier.fillMaxSize()) {
        if (tab < 0) {
            AdminHome(user, campus, counts, onBack) { tab = it }
        } else {
            AdminSectionView(tab, db, campus, { tab = -1 }) { tab = it }
        }
    }
}

private class AdminSection(val emoji: String, val title: String, val sub: String, val urgent: Boolean)

/** In the same order as the screens in AdminSectionView. */
private val adminSections = listOf(
    AdminSection("\uD83D\uDCC8", "Stats", "Users and listings at a glance", false),
    AdminSection("\uD83C\uDFEB", "Campuses", "Activity on each campus", false),
    AdminSection("\uD83D\uDC65", "Users", "Search and manage students", false),
    AdminSection("\uD83D\uDEA9", "Reports", "Review flagged listings", true),
    AdminSection("\uD83D\uDEAB", "Banned", "People who can't use the app", false),
    AdminSection("\uD83D\uDCE6", "Listings", "Browse and moderate listings", false),
    AdminSection("\uD83C\uDF81", "Deals", "Brand offers shown on Home", false),
    AdminSection("\u2705", "Verify", "Student badge requests", true),
    AdminSection("\uD83D\uDDD1\uFE0F", "Deletions", "Account deletion requests", true),
    AdminSection("\uD83D\uDCE3", "Notices", "Messages for every student", false)
)

private class AdminCounts(val reports: Int, val verify: Int, val deletions: Int, val banned: Int)

private fun adminBadge(i: Int, c: AdminCounts): Int =
    if (i == 3) c.reports else if (i == 7) c.verify else if (i == 8) c.deletions else if (i == 4) c.banned else 0

@Composable
private fun rememberAdminCounts(db: FirebaseFirestore): AdminCounts {
    var reports by remember { mutableStateOf(0) }
    var verify by remember { mutableStateOf(0) }
    var deletions by remember { mutableStateOf(0) }
    var banned by remember { mutableStateOf(0) }
    DisposableEffect(Unit) {
        val r1 = db.collection("reports")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(300)
            .addSnapshotListener { snap, e ->
                if (e == null) {
                    reports = snap?.documents.orEmpty().count {
                        (it.getString("status") ?: "open") != "resolved" && !(it.getString("sellerId") ?: "").isBlank()
                    }
                }
            }
        val r2 = db.collection("verifyRequests")
            .whereEqualTo("status", "pending")
            .addSnapshotListener { snap, e -> if (e == null) verify = snap?.size() ?: 0 }
        val r3 = db.collection("deletionRequests")
            .addSnapshotListener { snap, e ->
                if (e == null) deletions = snap?.documents.orEmpty().count { it.getBoolean("done") != true }
            }
        val r4 = db.collection("bannedUsers")
            .addSnapshotListener { snap, e -> if (e == null) banned = snap?.size() ?: 0 }
        onDispose {
            r1.remove()
            r2.remove()
            r3.remove()
            r4.remove()
        }
    }
    return AdminCounts(reports, verify, deletions, banned)
}

@Composable
private fun AdminHome(user: FirebaseUser, campus: String, counts: AdminCounts, onBack: () -> Unit, onOpen: (Int) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item { Entrance(0) { AdminHeader(user, campus, onBack) } }
        item { Entrance(1) { AdminAttention(counts, onOpen) } }
        item { Entrance(2) { AdminGroup("Moderate", listOf(3, 4, 7, 8), counts, onOpen) } }
        item { Entrance(3) { AdminGroup("Content", listOf(5, 6, 9), counts, onOpen) } }
        item { Entrance(4) { AdminGroup("People and campuses", listOf(2, 1), counts, onOpen) } }
        item { Entrance(5) { AdminGroup("Insights", listOf(0), counts, onOpen) } }
    }
}

@Composable
private fun AdminHeader(user: FirebaseUser, campus: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        CircleIconButton(Icons.Default.ArrowBack, "Back", onBack)
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(BrandBright).padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center
            ) { Text("\uD83D\uDEE1\uFE0F", fontSize = 26.sp) }
            Column(Modifier.weight(1f)) {
                Text("Admin panel", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = OnBrand)
                Text(user.email ?: "", fontSize = 13.sp, color = OnBrand.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Campus: " + campus, fontSize = 12.sp, color = OnBrand.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AdminAttention(counts: AdminCounts, onOpen: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            "NEEDS ATTENTION",
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = TextSecondary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AdminAlert("\uD83D\uDEA9", "Reports", counts.reports, true) { onOpen(3) }
            AdminAlert("\u2705", "Verify", counts.verify, true) { onOpen(7) }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AdminAlert("\uD83D\uDDD1\uFE0F", "Deletions", counts.deletions, true) { onOpen(8) }
            AdminAlert("\uD83D\uDEAB", "Banned", counts.banned, false) { onOpen(4) }
        }
    }
}

@Composable
private fun RowScope.AdminAlert(emoji: String, label: String, n: Int, urgent: Boolean, onClick: () -> Unit) {
    val shown by animateIntAsState(n, tween(500), label = "alert")
    val hot = urgent && n > 0
    Column(
        Modifier
            .weight(1f)
            .card(RoundedCornerShape(22.dp))
            .then(if (hot) Modifier.background(Danger.copy(alpha = 0.10f)) else Modifier)
            .pressScale(onClick, 0.96f)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 18.sp)
            Spacer(Modifier.weight(1f))
            Text(shown.toString(), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = if (hot) Danger else TextPrimary)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Text(if (hot) "Needs review" else if (urgent) "All clear" else "Total", fontSize = 11.sp, color = TextSecondary)
    }
}

@Composable
private fun AdminGroup(title: String, indices: List<Int>, counts: AdminCounts, onOpen: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            title.uppercase(),
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = TextSecondary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
        )
        Column(Modifier.fillMaxWidth().card(RoundedCornerShape(24.dp))) {
            for ((k, i) in indices.withIndex()) {
                if (k > 0) Box(Modifier.padding(start = 64.dp, end = 16.dp).fillMaxWidth().height(1.dp).background(Border))
                AdminRow(adminSections[i], adminBadge(i, counts)) { onOpen(i) }
            }
        }
    }
}

@Composable
private fun AdminRow(s: AdminSection, badge: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressScale(onClick, 0.99f).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Purple.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) { Text(s.emoji, fontSize = 18.sp) }
        Column(Modifier.weight(1f)) {
            Text(s.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
            Text(s.sub, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (badge > 0) {
            Text(
                badge.toString(),
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (s.urgent) Color.White else TextPrimary,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (s.urgent) Danger else Surface2)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
        Text("\u203A", color = TextSecondary, fontSize = 22.sp)
    }
}

@Composable
private fun ColumnScope.AdminSectionView(index: Int, db: FirebaseFirestore, campus: String, onHome: () -> Unit, onJump: (Int) -> Unit) {
    val s = adminSections[index]
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircleIconButton(Icons.Default.ArrowBack, "Back to admin home", onHome)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(s.emoji + " " + s.title, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Text(s.sub, fontSize = 12.sp, color = TextSecondary)
        }
    }
    Spacer(Modifier.height(12.dp))
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(adminSections.size) { i -> Chip(adminSections[i].title, i == index) { onJump(i) } }
    }
    Spacer(Modifier.height(4.dp))
    Box(Modifier.weight(1f)) {
        when (index) {
            0 -> StatsTab(db)
            1 -> CampusesTab(db)
            2 -> UsersTab(db)
            3 -> ReportsTab(db)
            4 -> BannedTab(db)
            5 -> ListingsTab(db)
            6 -> DealsTab(db, campus)
            7 -> VerifyTab(db)
            8 -> DeletionsTab(db)
            else -> NoticesTab(db)
        }
    }
}

@Composable
fun AdminPill(label: String, onClick: () -> Unit, filled: Boolean = false, color: Color = TextPrimary) {
    val shape = RoundedCornerShape(50)
    val bright = filled && color == Purple
    Box(
        Modifier
            .pressScale(onClick, 0.94f)
            .heightIn(min = 44.dp)
            .clip(shape)
            .then(
                when {
                    bright -> Modifier.background(BrandBright)
                    filled -> Modifier.background(color)
                    else -> Modifier.background(CardBg)
                }
            )
            .border(
                1.dp,
                if (filled) Brush.verticalGradient(listOf(Color(0xB3FFFFFF), Color(0x1AFFFFFF)))
                else Brush.verticalGradient(listOf(GlassEdgeTop, GlassEdgeBottom)),
                shape
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (bright) OnBrand else if (filled) Color.White else color
        )
    }
}

@Composable
fun EmptyNote(emoji: String, title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 28.dp).card(RoundedCornerShape(24.dp)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(emoji, fontSize = 44.sp)
        Spacer(Modifier.height(10.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        Spacer(Modifier.height(4.dp))
        Text(body, fontSize = 13.sp, color = TextSecondary, textAlign = TextAlign.Center)
    }
}

// ---------- Reports ----------
