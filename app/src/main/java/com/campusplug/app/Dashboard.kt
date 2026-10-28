package com.campusplug.app

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/*
 * Inventory. One rule keeps every number honest:
 *   started with + restocked - sold - written off (+ other changes) = in stock now
 * "In stock now" always comes from the listing itself. Sold, restocked and written-off
 * units come from the log in users/{uid}/sales (an entry without a type is a sale).
 * "Started with" is worked out from those, so the line always adds up.
 */

private val InvGood = Color(0xFF2E9E6B)
private val InvWarn = Color(0xFFE0A100)

private class InvMove(val listingId: String, val title: String, val type: String, val qty: Int, val total: Double, val buyer: String, val at: Long)

private class InvTally {
    var sold = 0
    var added = 0
    var removed = 0
    var revenue = 0.0
}

private class InvAsk(val kind: String, val l: Listing)

private class InvTotals(
    val units: Int,
    val value: Double,
    val healthy: Int,
    val low: Int,
    val out: Int,
    val soldEver: Int,
    val soldUnits: Int,
    val revenue: Double,
    val pricedUnits: Int,
    val restocked: Int
)

/** Changes the stock in one safe step. Reports how many units actually moved (it never goes below 0 or above 999). */
fun adjustStock(db: FirebaseFirestore, listingId: String, delta: Int, onDone: (Boolean, Int) -> Unit) {
    val ref = db.collection("listings").document(listingId)
    db.runTransaction { tr ->
        val snap = tr.get(ref)
        val cur = if (snap.getString("status") == "sold") 0 else (snap.getLong("quantity") ?: 0L).toInt()
        var next = cur + delta
        if (next < 0) next = 0
        if (next > 999) next = 999
        val upd = hashMapOf<String, Any>("quantity" to next)
        upd["status"] = if (next == 0) "sold" else "active"
        tr.update(ref, upd)
        next - cur
    }.addOnSuccessListener { onDone(true, it) }
        .addOnFailureListener { onDone(false, 0) }
}

/** Logs a restock or a write-off (type "restock" or "remove"). */
fun recordStockMove(db: FirebaseFirestore, sellerId: String, l: Listing, type: String, qty: Int) {
    val rec = hashMapOf<String, Any>(
        "listingId" to l.id,
        "title" to l.title,
        "type" to type,
        "qty" to qty,
        "unitPrice" to l.price,
        "total" to 0.0,
        "buyerId" to "",
        "buyerName" to "",
        "at" to Timestamp(Date())
    )
    db.collection("users").document(sellerId).collection("sales").add(rec)
}

private fun invMoney(x: Double): Double = Math.round(x * 100.0) / 100.0

private fun invKes(x: Double): String =
    if (x == Math.floor(x)) formatPrice(x) else "KSh " + "%,.2f".format(x)

private fun invOut(l: Listing): Boolean = l.status == "sold" || l.quantity <= 0

private fun invNow(l: Listing): Int = if (invOut(l)) 0 else l.quantity

private fun invStart(l: Listing, t: InvTally): Int {
    val raw = invNow(l) + t.sold + t.removed - t.added
    return if (raw < 0) 0 else raw
}

private fun invTallyOf(moves: List<InvMove>): Map<String, InvTally> {
    val out = HashMap<String, InvTally>()
    for (m in moves) {
        val t = out.getOrPut(m.listingId) { InvTally() }
        if (m.type == "restock") t.added += m.qty
        else if (m.type == "remove") t.removed += m.qty
        else {
            t.sold += m.qty
            t.revenue += m.total
        }
    }
    return out
}

private fun invStartOfDay(offset: Int): Long {
    val c = Calendar.getInstance()
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    c.add(Calendar.DAY_OF_YEAR, offset)
    return c.timeInMillis
}

private fun invCutoff(period: Int): Long {
    val day = 86400000L
    val now = System.currentTimeMillis()
    return if (period == 0) now - 7 * day else if (period == 1) now - 30 * day else 0L
}

private fun invIsSale(m: InvMove): Boolean = m.type != "restock" && m.type != "remove"

private fun invWeek(moves: List<InvMove>): IntArray {
    val out = IntArray(7)
    for (i in 0..6) {
        val from = invStartOfDay(i - 6)
        val to = invStartOfDay(i - 5)
        for (m in moves) {
            if (invIsSale(m) && m.at >= from && m.at < to) out[i] += m.qty
        }
    }
    return out
}

private fun invTotals(stocked: List<Listing>, inPeriod: List<InvMove>, tallies: Map<String, InvTally>, lowAt: Int): InvTotals {
    var units = 0
    var value = 0.0
    var healthy = 0
    var low = 0
    var out = 0
    var soldEver = 0
    for (l in stocked) {
        val n = invNow(l)
        units += n
        if (l.hasPrice) value += l.price * n
        if (invOut(l)) out += 1 else if (n <= lowAt) low += 1 else healthy += 1
        soldEver += (tallies[l.id] ?: InvTally()).sold
    }
    var soldUnits = 0
    var pricedUnits = 0
    var revenue = 0.0
    var restocked = 0
    for (m in inPeriod) {
        if (m.type == "restock") restocked += m.qty
        else if (invIsSale(m)) {
            soldUnits += m.qty
            revenue += m.total
            if (m.total > 0.0) pricedUnits += m.qty
        }
    }
    return InvTotals(units, value, healthy, low, out, soldEver, soldUnits, revenue, pricedUnits, restocked)
}

private fun invPasses(l: Listing, filter: Int, lowAt: Int, query: String): Boolean {
    val out = invOut(l)
    val okFilter = if (filter == 1) !out else if (filter == 2) (!out && l.quantity <= lowAt) else if (filter == 3) out else true
    val okQuery = query.isBlank() || l.title.contains(query.trim(), ignoreCase = true)
    return okFilter && okQuery
}

private fun invSorted(list: List<Listing>, sort: Int, lowAt: Int, tallies: Map<String, InvTally>): List<Listing> {
    if (sort == 1) return list.sortedBy { it.title.lowercase() }
    if (sort == 2) return list.sortedByDescending { invNow(it) }
    if (sort == 3) return list.sortedByDescending { (tallies[it.id] ?: InvTally()).sold }
    return list.sortedBy {
        val n = invNow(it)
        val rank = if (invOut(it)) 0 else if (n <= lowAt) 1 else 2
        rank * 100000 + n
    }
}

@Composable
fun DashboardContent(
    user: FirebaseUser,
    chatCounts: Map<String, Int>,
    onOpen: (Listing) -> Unit
) {
    val db = remember { FirebaseFirestore.getInstance() }
    var mine by remember { mutableStateOf(emptyList<Listing>()) }
    var moves by remember { mutableStateOf(emptyList<InvMove>()) }
    var loaded by remember { mutableStateOf(false) }
    var period by remember { mutableStateOf(1) }
    var filter by remember { mutableStateOf(0) }
    var sort by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var lowAt by remember { mutableStateOf(2) }
    var open by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf<InvAsk?>(null) }
    var showAll by remember { mutableStateOf(false) }

    DisposableEffect(user.uid) {
        val reg = db.collection("listings")
            .whereEqualTo("sellerId", user.uid)
            .addSnapshotListener { snap, e ->
                if (e == null) {
                    mine = snap?.documents.orEmpty()
                        .map { it.toListing() }
                        .filter { it.status != "removed" }
                        .sortedByDescending { it.createdAt }
                }
                loaded = true
            }
        onDispose { reg.remove() }
    }

    DisposableEffect(user.uid) {
        val reg = db.collection("users").document(user.uid).collection("sales")
            .orderBy("at", Query.Direction.DESCENDING)
            .limit(500)
            .addSnapshotListener { snap, e ->
                if (e == null) {
                    moves = snap?.documents.orEmpty().map { d ->
                        InvMove(
                            d.getString("listingId") ?: "",
                            d.getString("title") ?: "",
                            d.getString("type") ?: "sale",
                            (d.getLong("qty") ?: 1L).toInt(),
                            d.getDouble("total") ?: 0.0,
                            d.getString("buyerName") ?: "",
                            try { d.millis("at") } catch (x: Exception) { 0L }
                        )
                    }
                }
            }
        onDispose { reg.remove() }
    }

    val stocked = mine.filter { it.hasStock }
    val tallies = invTallyOf(moves)
    val inPeriod = moves.filter { it.at >= invCutoff(period) }
    val totals = invTotals(stocked, inPeriod, tallies, lowAt)
    val shown = invSorted(stocked.filter { invPasses(it, filter, lowAt, query) }, sort, lowAt, tallies)

    SheetTitle("Inventory")
    Spacer(Modifier.height(4.dp))
    Text("Every unit accounted for.", color = TextSecondary, fontSize = 14.sp)
    Spacer(Modifier.height(14.dp))

    InvPeriodChips(period) { period = it }
    Spacer(Modifier.height(12.dp))
    InvHero(totals, stocked.size, period)
    Spacer(Modifier.height(12.dp))
    InvHealth(totals) { filter = it }
    Spacer(Modifier.height(12.dp))
    InvWeekCard(invWeek(moves))

    Spacer(Modifier.height(22.dp))
    Text("Your stock", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = TextPrimary)
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Search your items") },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(10.dp))
    InvFilterChips(filter, totals) { filter = it }
    Spacer(Modifier.height(8.dp))
    InvSortChips(sort) { sort = it }
    Spacer(Modifier.height(6.dp))
    InvLowSetting(lowAt) { lowAt = it }
    Spacer(Modifier.height(10.dp))

    if (loaded && stocked.isEmpty()) {
        InvEmpty("No stock to track yet", "Post an item with a quantity and it will show up here.")
    } else if (loaded && shown.isEmpty()) {
        InvEmpty("Nothing matches", "Try a different search or filter.")
    }
    for (l in shown) {
        InvItemCard(
            l = l,
            t = tallies[l.id] ?: InvTally(),
            lowAt = lowAt,
            expanded = open == l.id,
            onToggle = { open = if (open == l.id) "" else l.id },
            onAsk = { kind ->
                if (kind != "restock" && invOut(l)) {
                    toast("Nothing in stock to take out.")
                } else if (kind == "restock" && invNow(l) >= 999) {
                    toast("Stock is already full.")
                } else {
                    ask = InvAsk(kind, l)
                }
            },
            onView = { onOpen(l) }
        )
        Spacer(Modifier.height(12.dp))
    }

    Spacer(Modifier.height(12.dp))
    InvActivity(inPeriod, period, showAll) { showAll = !showAll }
    Spacer(Modifier.height(24.dp))

    val a = ask
    if (a != null) {
        InvDialog(a, db, user.uid) { ask = null }
    }
}

@Composable
private fun InvPeriodChips(period: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("Last 7 days", period == 0) { onPick(0) }
        Chip("Last 30 days", period == 1) { onPick(1) }
        Chip("All time", period == 2) { onPick(2) }
    }
}

@Composable
private fun InvFilterChips(filter: Int, t: InvTotals, onPick: (Int) -> Unit) {
    val all = t.healthy + t.low + t.out
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("All " + all, filter == 0) { onPick(0) }
        Chip("In stock " + (t.healthy + t.low), filter == 1) { onPick(1) }
        Chip("Low " + t.low, filter == 2) { onPick(2) }
        Chip("Sold out " + t.out, filter == 3) { onPick(3) }
    }
}

@Composable
private fun InvSortChips(sort: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Sort", fontSize = 13.sp, color = TextSecondary)
        Chip("Needs attention", sort == 0) { onPick(0) }
        Chip("A to Z", sort == 1) { onPick(1) }
        Chip("Most stock", sort == 2) { onPick(2) }
        Chip("Best sellers", sort == 3) { onPick(3) }
    }
}

@Composable
private fun InvLowSetting(lowAt: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Warn me at " + lowAt + " or fewer", fontSize = 13.sp, color = TextSecondary, modifier = Modifier.weight(1f))
        Text(
            "\u2212",
            fontSize = 24.sp,
            color = Purple,
            modifier = Modifier.size(40.dp).pressScale({ if (lowAt > 1) onChange(lowAt - 1) }, 0.9f).wrapContentSize(Alignment.Center)
        )
        Text(
            "+",
            fontSize = 24.sp,
            color = Purple,
            modifier = Modifier.size(40.dp).pressScale({ if (lowAt < 20) onChange(lowAt + 1) }, 0.9f).wrapContentSize(Alignment.Center)
        )
    }
}

@Composable
private fun InvHero(t: InvTotals, items: Int, period: Int) {
    val label = if (period == 0) "last 7 days" else if (period == 1) "last 30 days" else "all time"
    val avg = if (t.pricedUnits > 0) invKes(invMoney(t.revenue / t.pricedUnits)) else "-"
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(BrandBright).padding(18.dp)
    ) {
        Text("Stock value", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OnBrand.copy(alpha = 0.7f))
        Text(invKes(invMoney(t.value)), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = OnBrand, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(t.units.toString() + " units across " + items + (if (items == 1) " item" else " items"), fontSize = 13.sp, color = OnBrand.copy(alpha = 0.75f))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0x33FFFFFF)).padding(vertical = 12.dp, horizontal = 6.dp)) {
            InvHeroStat(invKes(invMoney(t.revenue)), "Revenue")
            InvHeroStat(t.soldUnits.toString(), "Units sold")
            InvHeroStat(avg, "Avg price")
        }
        Spacer(Modifier.height(8.dp))
        Text("Sales figures cover the " + label + ".", fontSize = 11.sp, color = OnBrand.copy(alpha = 0.7f))
    }
}

@Composable
private fun RowScope.InvHeroStat(value: String, label: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = OnBrand, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, fontSize = 11.sp, color = OnBrand.copy(alpha = 0.75f))
    }
}

@Composable
private fun InvHealth(t: InvTotals, onPick: (Int) -> Unit) {
    val total = t.healthy + t.low + t.out
    val denom = t.soldEver + t.units
    val through = if (denom > 0) Math.round(t.soldEver * 100.0 / denom).toInt() else 0
    Column(Modifier.fillMaxWidth().card(RoundedCornerShape(24.dp)).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Stock health", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = TextPrimary, modifier = Modifier.weight(1f))
            Text("Sell-through " + through + "%", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Purple)
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50)).background(Surface2)) {
            if (t.healthy > 0) Box(Modifier.weight(t.healthy.toFloat()).fillMaxHeight().background(InvGood))
            if (t.low > 0) Box(Modifier.weight(t.low.toFloat()).fillMaxHeight().background(InvWarn))
            if (t.out > 0) Box(Modifier.weight(t.out.toFloat()).fillMaxHeight().background(Danger))
            if (total == 0) Box(Modifier.weight(1f).fillMaxHeight())
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            InvLegend(InvGood, t.healthy.toString() + " healthy") { onPick(1) }
            InvLegend(InvWarn, t.low.toString() + " low") { onPick(2) }
            InvLegend(Danger, t.out.toString() + " sold out") { onPick(3) }
        }
    }
}

@Composable
private fun InvLegend(color: Color, text: String, onClick: () -> Unit) {
    Row(Modifier.pressScale(onClick, 0.95f).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, fontSize = 12.sp, color = TextSecondary)
    }
}

@Composable
private fun InvWeekCard(week: IntArray) {
    var mx = 0
    var sum = 0
    for (v in week) {
        if (v > mx) mx = v
        sum += v
    }
    val fmt = SimpleDateFormat("EEE", Locale.getDefault())
    Column(Modifier.fillMaxWidth().card(RoundedCornerShape(24.dp)).padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Units sold, last 7 days", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = TextPrimary, modifier = Modifier.weight(1f))
            Text(sum.toString() + " total", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Purple)
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in 0..6) {
                val v = week[i]
                val h = if (mx > 0) 6 + (50f * v / mx).toInt() else 4
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    if (v > 0) Text(v.toString(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                    Box(
                        Modifier.fillMaxWidth().height(h.dp).clip(RoundedCornerShape(8.dp))
                            .background(if (i == 6) Purple else Purple.copy(alpha = 0.35f))
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(fmt.format(Date(invStartOfDay(i - 6))).take(3), fontSize = 10.sp, color = TextSecondary, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun InvEmpty(title: String, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("\uD83D\uDCE6", fontSize = 48.sp)
        Spacer(Modifier.height(8.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        Spacer(Modifier.height(4.dp))
        Text(text, fontSize = 14.sp, color = TextSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun InvItemCard(
    l: Listing,
    t: InvTally,
    lowAt: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    onAsk: (String) -> Unit,
    onView: () -> Unit
) {
    val out = invOut(l)
    val n = invNow(l)
    val isLow = !out && n <= lowAt
    val tone = if (out) Danger else if (isLow) InvWarn else InvGood
    val status = if (out) (if (l.category == "Accommodation") "Full" else "Sold out") else if (isLow) "Low stock" else "Healthy"
    val peak = invStart(l, t) + t.added
    val cap = if (peak > n) peak else n
    val frac = if (cap > 0) n.toFloat() / cap else 0f

    Column(Modifier.fillMaxWidth().card(RoundedCornerShape(24.dp)).animateContentSize().padding(14.dp)) {
        Row(
            Modifier.fillMaxWidth().pressScale(onToggle, 0.98f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ListingImage(l, Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)), 24.sp, 200, 200)
            Column(Modifier.weight(1f)) {
                Text(l.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(l.priceText(), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Purple)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(Surface2)) {
                    Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(tone))
                }
                Spacer(Modifier.height(4.dp))
                Text(status, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = tone)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(n.toString(), fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = tone)
                Text("in stock", fontSize = 11.sp, color = TextSecondary)
            }
        }
        if (expanded) {
            Spacer(Modifier.height(12.dp))
            InvMath(l, t)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InvAction("+ Restock", 0) { onAsk("restock") }
                InvAction("Record sale", 1) { onAsk("sale") }
                InvAction("Write off", 2) { onAsk("remove") }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "View listing",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Purple,
                modifier = Modifier.pressScale(onView, 0.95f).padding(vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun RowScope.InvAction(label: String, style: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val bg = if (style == 0) Modifier.background(BrandBright) else Modifier.background(Surface2)
    Box(
        Modifier.weight(1f).heightIn(min = 46.dp).pressScale(onClick, 0.97f).clip(shape).then(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (style == 0) OnBrand else if (style == 2) Danger else TextPrimary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun InvMath(l: Listing, t: InvTally) {
    val now = invNow(l)
    val start = invStart(l, t)
    val other = now - (start + t.added - t.sold - t.removed)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface2).padding(12.dp)) {
        InvMathRow("Started with", start.toString(), TextPrimary, false)
        InvMathRow("+ Restocked", t.added.toString(), InvGood, false)
        InvMathRow("\u2212 Sold", t.sold.toString(), Purple, false)
        InvMathRow("\u2212 Written off", t.removed.toString(), Danger, false)
        if (other != 0) {
            InvMathRow("\u00B1 Changed outside this log", (if (other > 0) "+" else "") + other, TextSecondary, false)
        }
        InvMathRow("= In stock now", now.toString(), TextPrimary, true)
        if (t.sold > 0 && l.hasPrice) {
            Spacer(Modifier.height(6.dp))
            InvMathRow("Revenue from this item", invKes(invMoney(t.revenue)), TextPrimary, false)
            InvMathRow("Average price per unit", invKes(invMoney(t.revenue / t.sold)), TextPrimary, false)
        }
    }
}

@Composable
private fun InvMathRow(label: String, value: String, tone: Color, strong: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            fontSize = 13.sp,
            fontWeight = if (strong) FontWeight.ExtraBold else FontWeight.Normal,
            color = if (strong) TextPrimary else TextSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(value, fontSize = if (strong) 16.sp else 14.sp, fontWeight = FontWeight.ExtraBold, color = tone)
    }
}

@Composable
private fun InvActivity(inPeriod: List<InvMove>, period: Int, showAll: Boolean, onMore: () -> Unit) {
    val label = if (period == 0) "last 7 days" else if (period == 1) "last 30 days" else "all time"
    Text("Activity, " + label, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = TextPrimary)
    Spacer(Modifier.height(10.dp))
    if (inPeriod.isEmpty()) {
        InvEmpty("No activity yet", "Sales, restocks and write-offs will appear here.")
    } else {
        InvTimeline(inPeriod, showAll, onMore)
    }
}

@Composable
private fun InvTimeline(inPeriod: List<InvMove>, showAll: Boolean, onMore: () -> Unit) {
    val fmt = SimpleDateFormat("d MMM", Locale.getDefault())
    val rows = if (showAll) inPeriod.take(40) else inPeriod.take(8)
    val today = invStartOfDay(0)
    val yesterday = invStartOfDay(-1)
    var lastDay = ""
    Column(Modifier.fillMaxWidth().card(RoundedCornerShape(24.dp)).padding(14.dp)) {
        for (m in rows) {
            val day = if (m.at >= today) "Today" else if (m.at >= yesterday) "Yesterday" else if (m.at > 0L) fmt.format(Date(m.at)) else "Earlier"
            if (day != lastDay) {
                Text(day, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextSecondary, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
                lastDay = day
            }
            InvMoveRow(m)
        }
    }
    if (inPeriod.size > 8) {
        Spacer(Modifier.height(10.dp))
        Chip(if (showAll) "Show less" else "Show more", false) { onMore() }
    }
}

@Composable
private fun InvMoveRow(m: InvMove) {
    val isRestock = m.type == "restock"
    val isRemove = m.type == "remove"
    val tone = if (isRestock) InvGood else if (isRemove) Danger else Purple
    val symbol = if (isRestock) "+" else if (isRemove) "\u2212" else "\u2713"
    val what = if (isRestock) "Restocked" else if (isRemove) "Written off" else "Sold"
    val who = if (m.buyer.isNotBlank()) " to " + m.buyer else ""
    val right = if (isRestock) "+" + m.qty else if (isRemove) "\u2212" + m.qty else if (m.total > 0.0) invKes(m.total) else "Free"
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(tone.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Text(symbol, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = tone)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(what + " " + m.qty + (if (m.qty == 1) " unit" else " units") + who, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(right, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = tone)
    }
}

@Composable
private fun InvDialog(a: InvAsk, db: FirebaseFirestore, uid: String, onClose: () -> Unit) {
    val l = a.l
    val cur = invNow(l)
    val most = if (a.kind == "restock") 999 - cur else cur
    val title = if (a.kind == "restock") "Restock" else if (a.kind == "sale") "Record a sale" else "Write off stock"
    val go = if (a.kind == "restock") "Add to stock" else if (a.kind == "sale") "Record sale" else "Write off"
    var n by remember { mutableStateOf(1) }
    val pick = if (n > most) most else if (n < 1) 1 else n
    val after = if (a.kind == "restock") cur + pick else cur - pick

    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Surface1,
        title = { Text(title, fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(l.title, fontSize = 14.sp, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(48.dp).pressScale({ if (n > 1) n = n - 1 }, 0.9f).clip(CircleShape).background(Surface2),
                        contentAlignment = Alignment.Center
                    ) { Text("\u2212", fontSize = 26.sp, color = Purple) }
                    Text(
                        pick.toString(),
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary,
                        modifier = Modifier.widthIn(min = 80.dp),
                        textAlign = TextAlign.Center
                    )
                    Box(
                        Modifier.size(48.dp).pressScale({ if (n < most) n = n + 1 }, 0.9f).clip(CircleShape).background(Surface2),
                        contentAlignment = Alignment.Center
                    ) { Text("+", fontSize = 26.sp, color = Purple) }
                }
                Spacer(Modifier.height(8.dp))
                Chip("Max (" + most + ")", pick == most) { n = most }
                Spacer(Modifier.height(10.dp))
                Text(
                    cur.toString() + (if (a.kind == "restock") " + " else " \u2212 ") + pick + " = " + after + " in stock",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                if (a.kind == "sale" && l.hasPrice) {
                    Text(
                        pick.toString() + " \u00D7 " + invKes(l.price) + " = " + invKes(invMoney(l.price * pick)),
                        fontSize = 13.sp,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onClose()
                invApply(db, uid, a, pick)
            }) { Text(go, fontWeight = FontWeight.ExtraBold) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    )
}

private fun invApply(db: FirebaseFirestore, uid: String, a: InvAsk, n: Int) {
    val l = a.l
    val delta = if (a.kind == "restock") n else -n
    adjustStock(db, l.id, delta) { ok, applied ->
        if (!ok) {
            toast("Couldn't update the stock. Try again.")
        } else if (applied == 0) {
            toast("Nothing changed.")
        } else {
            val q = if (applied < 0) -applied else applied
            if (a.kind == "sale") recordSale(db, uid, l, q, "", "Walk-in") else recordStockMove(db, uid, l, a.kind, q)
            toast(if (a.kind == "restock") "Added " + q else if (a.kind == "sale") "Sale recorded: " + q else "Wrote off " + q)
        }
    }
}
