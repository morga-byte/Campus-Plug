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

private fun DocumentSnapshot.safeMillis(field: String): Long = try { millis(field) } catch (e: Exception) { 0L }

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

private fun toast(context: Context, message: String) {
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
private fun AdminPill(label: String, onClick: () -> Unit, filled: Boolean = false, color: Color = TextPrimary) {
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
private fun EmptyNote(emoji: String, title: String, body: String) {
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

@Composable
private fun ReportsTab(db: FirebaseFirestore) {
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

@Composable
private fun BannedTab(db: FirebaseFirestore) {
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
private fun ListingsTab(db: FirebaseFirestore) {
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

@Composable
private fun DealsTab(db: FirebaseFirestore, campus: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var deals by remember { mutableStateOf(emptyList<BrandDeal>()) }
    var error by remember { mutableStateOf<String?>(null) }

    var brand by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var sub by remember { mutableStateOf("") }
    var big by remember { mutableStateOf("") }
    var button by remember { mutableStateOf("View deal") }
    var link by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(14) }
    var allCampuses by remember { mutableStateOf(true) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var posting by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) photo = uri
    }

    DisposableEffect(Unit) {
        val reg = db.collection("brandDeals")
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                deals = snap?.documents.orEmpty().map { it.toDeal() }.sortedByDescending { it.createdAt }
            }
        onDispose { reg.remove() }
    }

    fun publish() {
        if (brand.isBlank()) { formError = "Add the brand name."; return }
        if (title.isBlank()) { formError = "Add a headline."; return }
        if (!link.trim().startsWith("https://")) { formError = "The link must start with https://"; return }
        posting = true
        formError = null
        scope.launch {
            var imageUrl = ""
            val p = photo
            if (p != null) {
                val uploaded = uploadImage(context, p)
                if (uploaded == null) {
                    posting = false
                    formError = "Couldn't upload the photo. " + lastUploadError
                    return@launch
                }
                imageUrl = uploaded
            }
            val expires = Timestamp(java.util.Date(System.currentTimeMillis() + days * 86_400_000L))
            val data = hashMapOf<String, Any>(
                "brand" to brand.trim(),
                "title" to title.trim(),
                "sub" to sub.trim(),
                "big" to big.trim(),
                "button" to button.trim().ifBlank { "View deal" },
                "linkUrl" to link.trim(),
                "imageUrl" to imageUrl,
                "campus" to (if (allCampuses) "ALL" else campus),
                "active" to true,
                "expiresAt" to expires,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("brandDeals").add(data)
                .addOnSuccessListener {
                    posting = false
                    brand = ""; title = ""; sub = ""; big = ""; button = "View deal"; link = ""; photo = null
                    toast(context, "Brand deal is live")
                }
                .addOnFailureListener {
                    posting = false
                    formError = it.message ?: "Couldn't publish the deal."
                }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), 0.72f).padding(16.dp)) {
                Text("New brand deal", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                Text(
                    "Shows as a Sponsored slide in the Home banner.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(12.dp))
                DealField(brand, { brand = it }, "Brand name")
                DealField(title, { title = it }, "Headline, for example Student data bundles")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { DealField(sub, { sub = it }, "Small text (Get)") }
                    Box(Modifier.weight(1f)) { DealField(big, { big = it }, "Big text (10% off)") }
                }
                DealField(button, { button = it }, "Button text")
                DealField(link, { link = it }, "Link (must start with https://)")

                Spacer(Modifier.height(6.dp))
                Text("Runs for", fontSize = 12.sp, color = TextSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7, 14, 30).forEach { d -> Chip("$d days", days == d) { days = d } }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("All campuses", allCampuses) { allCampuses = true }
                    Chip("Only my campus", !allCampuses) { allCampuses = false }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val p = photo
                    if (p != null) {
                        LocalImage(p, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
                        Spacer(Modifier.width(10.dp))
                        AdminPill("Remove photo", { photo = null }, color = Danger)
                    } else {
                        AdminPill("Add banner photo", { picker.launch("image/*") })
                    }
                }
                if (formError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(formError!!, color = Danger, fontSize = 13.sp)
                }
                Spacer(Modifier.height(14.dp))
                PrimaryButton("Publish deal", { publish() }, Modifier.fillMaxWidth(), loading = posting)
            }
        }

        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        if (deals.isEmpty()) {
            item { EmptyNote("🎁", "No brand deals yet", "Create one above and it appears on Home right away.") }
        }
        items(deals, key = { it.id }) { d ->
            val now = System.currentTimeMillis()
            val live = d.active && d.expiresAt > now
            val daysLeft = ((d.expiresAt - now) / 86_400_000L).coerceAtLeast(0)
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(d.brand, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(d.title, fontSize = 13.sp, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (live) "Live, $daysLeft days left" else "Expired") + ", " + (if (d.campus == "ALL") "all campuses" else d.campus),
                        fontSize = 11.sp,
                        color = if (live) PurpleLight else TextSecondary
                    )
                }
                AdminPill("Delete", {
                    scope.launch {
                        try {
                            db.collection("brandDeals").document(d.id).delete().awaitTask()
                            toast(context, "Deal deleted")
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Couldn't delete.")
                        }
                    }
                }, color = Danger)
            }
        }
    }
}

@Composable
private fun DealField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )
}


// ---------- Verify (approve student badges) ----------

data class VerifyRequest(val uid: String, val name: String, val accountEmail: String, val campus: String, val requestedAt: Long)

@Composable
private fun VerifyTab(db: FirebaseFirestore) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var pending by remember { mutableStateOf(emptyList<VerifyRequest>()) }
    var verified by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val r1 = db.collection("verifyRequests").whereEqualTo("status", "pending").addSnapshotListener { snap, e ->
            if (e != null) {
                error = e.message
                return@addSnapshotListener
            }
            pending = snap?.documents.orEmpty().map {
                VerifyRequest(
                    it.id,
                    it.getString("name") ?: "Student",
                    it.getString("accountEmail") ?: "",
                    it.getString("campus") ?: "",
                    it.safeMillis("requestedAt")
                )
            }.sortedByDescending { it.requestedAt }
        }
        val r2 = db.collection("verifiedUsers").addSnapshotListener { snap, e ->
            if (e != null) return@addSnapshotListener
            verified = snap?.documents.orEmpty()
                .map { it.id to (it.getString("name") ?: "Student") }
                .sortedBy { it.second.lowercase() }
        }
        onDispose { r1.remove(); r2.remove() }
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        item { Text("Waiting for approval", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        if (pending.isEmpty()) {
            item { EmptyNote("📭", "No requests", "When a student taps Get verified, they show up here.") }
        }
        items(pending, key = { "p" + it.uid }) { r ->
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(r.name, 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.name, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.accountEmail, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.campus + " - " + timeAgo(r.requestedAt).lowercase(), fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdminPill("Approve", {
                        scope.launch {
                            try {
                                approveVerification(db, r.uid, r.name)
                                toast(context, "${r.name} is verified")
                            } catch (e: Exception) {
                                toast(context, e.message ?: "Couldn't approve.")
                            }
                        }
                    }, filled = true, color = Purple)
                    AdminPill("Reject", {
                        scope.launch {
                            try {
                                rejectVerification(db, r.uid)
                                toast(context, "Request rejected")
                            } catch (e: Exception) {
                                toast(context, e.message ?: "Couldn't reject.")
                            }
                        }
                    })
                }
            }
        }

        item { Text("Verified students (${verified.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        items(verified, key = { "v" + it.first }) { v ->
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(v.second, 42.dp)
                Spacer(Modifier.width(12.dp))
                Text(v.second, Modifier.weight(1f), fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AdminPill("Remove", {
                    scope.launch {
                        try {
                            revokeVerification(db, v.first)
                            toast(context, "${v.second} is no longer verified")
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Couldn't remove.")
                        }
                    }
                })
            }
        }
    }
}


// ---------- Stats (users and listings at a glance) ----------

@Composable
private fun RowScope.StatCard(label: String, value: String, hint: String = "") {
    Column(Modifier.weight(1f).card(RoundedCornerShape(20.dp)).padding(14.dp)) {
        Text(value, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
        if (hint.isNotBlank()) Text(hint, fontSize = 11.sp, color = TextSecondary)
    }
}

@Composable
private fun StatsTab(db: FirebaseFirestore) {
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
private fun UsersTab(db: FirebaseFirestore) {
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

data class CampusRow(val name: String, val users: Int, val active7: Int, val live: Int)

@Composable
private fun NumCell(text: String, bold: Boolean = false) {
    Box(Modifier.width(50.dp), contentAlignment = Alignment.CenterEnd) {
        Text(text, fontSize = 13.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, color = TextPrimary)
    }
}

@Composable
private fun CampusesTab(db: FirebaseFirestore) {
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

data class DeletionReq(val id: String, val uid: String, val urls: List<String>, val requestedAt: Long, val done: Boolean)

@Composable
private fun DeletionsTab(db: FirebaseFirestore) {
    val context = LocalContext.current
    var reqs by remember { mutableStateOf(emptyList<DeletionReq>()) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val reg = db.collection("deletionRequests")
            .orderBy("requestedAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                reqs = snap?.documents.orEmpty().map {
                    DeletionReq(
                        it.id,
                        it.getString("uid") ?: "",
                        (it.get("imageUrls") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                        it.safeMillis("requestedAt"),
                        it.getBoolean("done") ?: false
                    )
                }
            }
        onDispose { reg.remove() }
    }

    val waiting = reqs.filter { !it.done }
    val doneCount = reqs.count { it.done }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        item { Text("Waiting (${waiting.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        item {
            Text(
                "When someone deletes their account, their photos stay on the image host. Tap Copy photo links, delete those photos in Cloudinary's Media Library, then tap Mark done.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = TextSecondary
            )
        }
        if (waiting.isEmpty()) {
            item { EmptyNote("✅", "Nothing to clean up", "Deleted accounts with photos show up here.") }
        }
        items(waiting, key = { it.id }) { r ->
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
                Text(
                    "Deleted account - " + r.urls.size + (if (r.urls.size == 1) " photo" else " photos"),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    "id " + r.uid.take(6) + " - " + timeAgo(r.requestedAt).lowercase(),
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.urls.isNotEmpty()) {
                        AdminPill("Copy photo links", {
                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("photo links", r.urls.joinToString("\n")))
                            toast(context, "Links copied")
                        })
                    }
                    AdminPill("Mark done", {
                        db.collection("deletionRequests").document(r.id).update("done", true)
                            .addOnFailureListener { toast(context, it.message ?: "Couldn't update it.") }
                    }, filled = true, color = Purple)
                }
            }
        }
        if (doneCount > 0) {
            item { Text("Done: $doneCount", fontSize = 12.sp, color = TextSecondary) }
        }
    }
}

// ---------- Notices (announcement banner and forced update) ----------

@Composable
private fun NoticesTab(db: FirebaseFirestore) {
    val context = LocalContext.current
    val config = rememberAppConfig()
    val current = remember { appVersionCode(context) }
    var text by remember { mutableStateOf("") }
    var minText by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var seeded by remember { mutableStateOf(false) }

    LaunchedEffect(config.loaded) {
        if (config.loaded && !seeded) {
            text = config.noticeText
            minText = if (config.minVersion > 0L) config.minVersion.toString() else ""
            message = config.updateMessage
            link = config.updateUrl
            seeded = true
        }
    }

    fun save(data: Map<String, Any>, done: String) {
        db.collection("config").document("app").set(data, com.google.firebase.firestore.SetOptions.merge())
            .addOnSuccessListener { toast(context, done) }
            .addOnFailureListener { toast(context, it.message ?: "Couldn't save.") }
    }

    LazyColumn(
        Modifier.imePadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Announcement", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        item {
            Text(
                if (config.noticeOn && config.noticeText.isNotBlank()) "Live now: " + config.noticeText else "Nothing is showing right now.",
                fontSize = 12.sp,
                color = TextSecondary
            )
        }
        item {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 160) text = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("e.g. Hostel season is here. Post your rooms free!") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminPill("Publish", {
                    if (text.isBlank()) {
                        toast(context, "Type the announcement first")
                    } else {
                        save(
                            mapOf("noticeOn" to true, "noticeText" to text.trim(), "noticeId" to System.currentTimeMillis()),
                            "Announcement is live"
                        )
                    }
                }, filled = true, color = Purple)
                AdminPill("Turn off", { save(mapOf("noticeOn" to false), "Announcement turned off") })
            }
        }

        item { Text("Force an update", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        item {
            Text(
                "This phone has version code $current. Phones below the number you set see an Update screen and cannot use the app. You are never blocked. Only apps that already include this feature are affected.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = TextSecondary
            )
        }
        item {
            OutlinedTextField(
                value = minText,
                onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) minText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Minimum version code") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        item {
            OutlinedTextField(
                value = message,
                onValueChange = { if (it.length <= 160) message = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Message (optional)") },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        item {
            OutlinedTextField(
                value = link,
                onValueChange = { link = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Download link (https://...)") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminPill("Save", {
                    val n = minText.toLongOrNull() ?: 0L
                    if (link.isNotBlank() && !link.startsWith("https://")) {
                        toast(context, "The link must start with https://")
                    } else if (n <= 0L) {
                        toast(context, "Type a version code, or tap Switch off")
                    } else {
                        save(
                            mapOf("minVersion" to n, "updateMessage" to message.trim(), "updateUrl" to link),
                            "Saved. Phones below $n will be asked to update."
                        )
                    }
                }, filled = true, color = Purple)
                AdminPill("Switch off", {
                    minText = ""
                    save(mapOf("minVersion" to 0L), "Forced update is off")
                })
            }
        }
    }
}
