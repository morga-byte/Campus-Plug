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

/** Writes one line to the admin activity log. Quiet on failure so it never blocks an action. */
fun logAdmin(db: FirebaseFirestore, action: String, target: String, detail: String = "") {
    val who = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email ?: ""
    db.collection("adminLog").add(
        hashMapOf<String, Any>(
            "action" to action,
            "target" to target,
            "detail" to detail,
            "admin" to who,
            "at" to FieldValue.serverTimestamp()
        )
    )
}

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
    logAdmin(db, "ban", uid, name + ": " + reason)
}

suspend fun unbanAccount(db: FirebaseFirestore, uid: String) {
    db.collection("bannedUsers").document(uid).delete().awaitTask()
    val listings = db.collection("listings").whereEqualTo("sellerId", uid).get().awaitTask()
    for (d in listings.documents) {
        if (d.getString("status") == "removed" && d.getString("removedBy") == "ban") {
            d.reference.update(mapOf("status" to "active", "removedBy" to FieldValue.delete())).awaitTask()
        }
    }
    logAdmin(db, "unban", uid)
}

suspend fun resolveReports(db: FirebaseFirestore, ids: List<String>) {
    for (id in ids) db.collection("reports").document(id).update("status", "resolved").awaitTask()
    logAdmin(db, "resolve_reports", ids.firstOrNull() ?: "", ids.size.toString() + " report(s)")
}

suspend fun adminSetStatus(db: FirebaseFirestore, listingId: String, status: String) {
    db.collection("listings").document(listingId).update("status", status).awaitTask()
    logAdmin(db, if (status == "removed") "remove_listing" else "restore_listing", listingId)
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
    logAdmin(db, "feature", listingId, days.toString() + " days")
}

suspend fun adminUnfeature(db: FirebaseFirestore, listingId: String) {
    db.collection("listings").document(listingId)
        .update(mapOf("featured" to false, "featuredUntil" to 0)).awaitTask()
    logAdmin(db, "unfeature", listingId)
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
    var tab by remember { mutableStateOf(0) }
    val tabs = listOf("Stats", "Reports", "Verify", "Listings", "Users", "Wanted", "Deals", "Campuses", "Banned", "Deletions", "Notices", "Log")
    val attention = adminAttention(db)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircleIconButton(Icons.Default.ArrowBack, "Back", onBack)
            Spacer(Modifier.width(14.dp))
            Text("Admin panel", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        }
        Spacer(Modifier.height(14.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tabs.size) { i ->
                val n = attention[tabs[i]] ?: 0
                Chip(if (n > 0) tabs[i] + " (" + n + ")" else tabs[i], tab == i) { tab = i }
            }
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.weight(1f)) {
            when (tabs[tab]) {
                "Stats" -> StatsTab(db, attention) { name -> tab = tabs.indexOf(name).coerceAtLeast(0) }
                "Reports" -> ReportsTab(db)
                "Verify" -> VerifyTab(db)
                "Listings" -> ListingsTab(db)
                "Users" -> UsersTab(db)
                "Wanted" -> WantedAdminTab(db)
                "Deals" -> DealsTab(db, campus)
                "Campuses" -> CampusesTab(db)
                "Banned" -> BannedTab(db)
                "Deletions" -> DeletionsTab(db)
                "Log" -> LogTab(db)
                else -> NoticesTab(db)
            }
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
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(emoji, fontSize = 40.sp)
        Spacer(Modifier.height(10.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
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
    var error by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("All") }
    var limit by remember { mutableStateOf(80L) }

    DisposableEffect(limit) {
        val reg = db.collection("listings")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(limit)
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
                "Featured" -> it.isFeatured
                "Sold" -> it.status == "sold"
                "Paused" -> it.paused
                "Removed" -> it.status == "removed"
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
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("All", "Featured", "Sold", "Paused", "Removed")) { f ->
                    Chip(f, filter == f) { filter = f }
                }
            }
        }
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        if (shown.isEmpty() && error == null) {
            item { Text("Nothing matches. Try another filter.", fontSize = 13.sp, color = TextSecondary) }
        }
        items(shown, key = { it.id }) { l ->
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ListingImage(l, Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Surface2), 22.sp, 200, 200)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.title, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(l.priceText(), fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text(
                            l.sellerName + ", " + l.category + ", " + l.status + (if (l.paused) ", paused" else "") +
                                (if (l.isFeatured) featuredNote(l) else "") + ", " + l.views + " views, " + l.saves + " saves",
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
        if (listings.size >= limit) {
            item { Row { AdminPill("Load 80 more", { limit += 80L }, filled = true, color = Purple) } }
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
    Column(Modifier.weight(1f).glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
        Text(value, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
        if (hint.isNotBlank()) Text(hint, fontSize = 11.sp, color = TextSecondary)
    }
}

@Composable
private fun StatsTab(db: FirebaseFirestore, attention: Map<String, Int>, onJump: (String) -> Unit) {
    var counts by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var dayLabels by remember { mutableStateOf<List<String>>(emptyList()) }
    var newUsersByDay by remember { mutableStateOf<List<Long>>(emptyList()) }
    var newListingsByDay by remember { mutableStateOf<List<Long>>(emptyList()) }
    var cats by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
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
            out["featured"] = listings.whereEqualTo("featured", true).count().get(AggregateSource.SERVER).awaitTask().count
            out["wanted"] = db.collection("wanted").whereEqualTo("status", "open").count().get(AggregateSource.SERVER).awaitTask().count
            counts = out

            // The last 7 days, one bar per day.
            val cal = java.util.Calendar.getInstance()
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
            cal.set(java.util.Calendar.MINUTE, 0)
            cal.set(java.util.Calendar.SECOND, 0)
            cal.set(java.util.Calendar.MILLISECOND, 0)
            val today = cal.timeInMillis
            val starts = (6 downTo 0).map { d -> today - d * 86_400_000L }
            val fmt = java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault())
            dayLabels = starts.map { fmt.format(java.util.Date(it)) }
            newUsersByDay = starts.map { s0 ->
                users.whereGreaterThanOrEqualTo("joinedAt", Timestamp(java.util.Date(s0)))
                    .whereLessThan("joinedAt", Timestamp(java.util.Date(s0 + 86_400_000L)))
                    .count().get(AggregateSource.SERVER).awaitTask().count
            }
            newListingsByDay = starts.map { s0 ->
                listings.whereGreaterThanOrEqualTo("createdAt", Timestamp(java.util.Date(s0)))
                    .whereLessThan("createdAt", Timestamp(java.util.Date(s0 + 86_400_000L)))
                    .count().get(AggregateSource.SERVER).awaitTask().count
            }
            cats = CATEGORIES.map { c ->
                c to listings.whereEqualTo("status", "active").whereEqualTo("category", c)
                    .count().get(AggregateSource.SERVER).awaitTask().count
            }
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
        item {
            val items = listOf(
                Triple("Reports", attention["Reports"] ?: 0, "accounts with open reports"),
                Triple("Verify", attention["Verify"] ?: 0, "verification requests"),
                Triple("Deletions", attention["Deletions"] ?: 0, "account deletions to clean up")
            ).filter { it.second > 0 }
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
                Text("Needs your attention", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                Spacer(Modifier.height(6.dp))
                if (items.isEmpty()) {
                    Text("All clear. Nothing is waiting for you.", fontSize = 13.sp, color = TextSecondary)
                }
                items.forEach { row ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clickable { onJump(row.first) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            row.second.toString() + " " + row.third,
                            modifier = Modifier.weight(1f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text("Open \u203A", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Purple)
                    }
                }
            }
        }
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
                StatCard("Featured now", v("featured"))
                StatCard("Open Wanted requests", v("wanted"))
            }
        }
        if (newUsersByDay.isNotEmpty()) {
            item { Text("Last 7 days", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
            item { BarChart("New students", newUsersByDay, dayLabels) }
            item { BarChart("New listings", newListingsByDay, dayLabels) }
        }
        if (cats.isNotEmpty()) {
            item { Text("Live listings by category", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
            item {
                val top = (cats.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cats.sortedByDescending { it.second }.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.first, modifier = Modifier.width(112.dp), fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Surface2)) {
                                Box(Modifier.fillMaxWidth(c.second.toFloat() / top.toFloat()).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Purple))
                            }
                            Text(c.second.toString(), modifier = Modifier.width(36.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary, textAlign = TextAlign.End)
                        }
                    }
                }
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


// ---------- Needs-attention counts (the numbers on the tabs) ----------

@Composable
private fun adminAttention(db: FirebaseFirestore): Map<String, Int> {
    var reports by remember { mutableStateOf(0) }
    var verify by remember { mutableStateOf(0) }
    var deletions by remember { mutableStateOf(0) }
    DisposableEffect(Unit) {
        val r1 = db.collection("reports")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(300)
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                reports = snap?.documents.orEmpty().map { it.toReport() }
                    .filter { it.status != "resolved" && it.sellerId.isNotBlank() }
                    .map { it.sellerId }.distinct().size
            }
        val r2 = db.collection("verifyRequests").whereEqualTo("status", "pending")
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                verify = snap?.size() ?: 0
            }
        val r3 = db.collection("deletionRequests")
            .orderBy("requestedAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                deletions = snap?.documents.orEmpty().count { !(it.getBoolean("done") ?: false) }
            }
        onDispose {
            r1.remove()
            r2.remove()
            r3.remove()
        }
    }
    return mapOf("Reports" to reports, "Verify" to verify, "Deletions" to deletions)
}

private fun featuredNote(l: Listing): String {
    if (l.featuredUntil <= 0L) return ", featured"
    val left = ((l.featuredUntil - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0L)
    return ", featured, $left days left"
}

@Composable
private fun BarChart(title: String, values: List<Long>, labels: List<String>) {
    val top = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().height(110.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            values.forEachIndexed { i, v ->
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Text(v.toString(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Spacer(Modifier.height(2.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height((60f * v.toFloat() / top.toFloat()).dp.coerceAtLeast(3.dp))
                            .clip(RoundedCornerShape(6.dp))
                            .background(Purple)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(labels.getOrElse(i) { "" }, fontSize = 10.sp, color = TextSecondary)
                }
            }
        }
    }
}

// ---------- Wanted board moderation ----------

@Composable
private fun WantedAdminTab(db: FirebaseFirestore) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var items by remember { mutableStateOf(emptyList<Wanted>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        val reg = db.collection("wanted")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                items = snap?.documents.orEmpty().map { it.toWanted() }
            }
        onDispose { reg.remove() }
    }

    val shown = items.filter {
        query.isBlank() || it.title.contains(query, ignoreCase = true) || it.userName.contains(query, ignoreCase = true)
    }
    val open = items.count { it.status == "open" }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search by request or student") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = fieldColors()
            )
        }
        item { Text("$open open of ${items.size} recent requests", fontSize = 12.sp, color = TextSecondary) }
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        if (shown.isEmpty() && error == null) {
            item { EmptyNote("\uD83D\uDD0E", "No requests", "Wanted requests from students show up here so you can remove bad ones.") }
        }
        items(shown, key = { it.id }) { w ->
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
                Text(w.title, fontWeight = FontWeight.Bold, color = TextPrimary)
                if (w.details.isNotBlank()) {
                    Text(w.details, fontSize = 13.sp, color = TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    w.userName + ", " + w.campus + ", " + w.status + (if (w.budget > 0L) ", budget " + formatPrice(w.budget.toDouble()) else "") +
                        (if (w.createdAt > 0L) ", " + timeAgo(w.createdAt) else ""),
                    fontSize = 11.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdminPill("Remove", {
                        scope.launch {
                            try {
                                db.collection("wanted").document(w.id).delete().awaitTask()
                                logAdmin(db, "remove_wanted", w.id, w.title)
                                toast(context, "Request removed")
                            } catch (e: Exception) {
                                toast(context, e.message ?: "Couldn't remove it.")
                            }
                        }
                    }, color = Danger)
                }
            }
        }
    }
}

// ---------- Activity log (what you did, and when) ----------

private fun logLabel(a: String): String = when (a) {
    "ban" -> "Banned an account"
    "unban" -> "Unbanned an account"
    "remove_listing" -> "Removed a listing"
    "restore_listing" -> "Restored a listing"
    "feature" -> "Featured a listing"
    "unfeature" -> "Removed a listing from featured"
    "approve_verify" -> "Verified a student"
    "reject_verify" -> "Rejected a verification"
    "revoke_verify" -> "Removed a verified badge"
    "remove_wanted" -> "Removed a Wanted request"
    "resolve_reports" -> "Resolved reports"
    else -> a
}

@Composable
private fun LogTab(db: FirebaseFirestore) {
    var rows by remember { mutableStateOf(emptyList<DocumentSnapshot>()) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val reg = db.collection("adminLog")
            .orderBy("at", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                rows = snap?.documents.orEmpty()
            }
        onDispose { reg.remove() }
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "The last 80 things done from this panel. It starts filling as soon as you use an action.",
                fontSize = 12.sp,
                color = TextSecondary
            )
        }
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        if (rows.isEmpty() && error == null) {
            item { EmptyNote("\uD83D\uDCDD", "Nothing yet", "Bans, removals, features and verifications will be listed here.") }
        }
        items(rows, key = { it.id }) { d ->
            val at = d.safeMillis("at")
            val detail = d.getString("detail").orEmpty()
            val target = d.getString("target").orEmpty()
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
                Text(logLabel(d.getString("action").orEmpty()), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                if (detail.isNotBlank()) Text(detail, fontSize = 13.sp, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (target.isNotBlank()) "id " + target.take(6) + ", " else "") + (if (at > 0L) timeAgo(at) else "just now"),
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }
        }
    }
}
