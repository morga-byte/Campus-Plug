package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

/**
 * Cart: things a student means to pick up. No in-app payment. Students meet on campus
 * and pay the seller, so "checkout" is a pre-filled chat message to each seller.
 * Stored in the student's own profile: users/{uid}.cart = {listingId: quantity}.
 */

/** Goods and food, priced or free. Services, rooms and swaps are arranged in chat. */
val Listing.canCart: Boolean
    get() = (kind == Kind.GOODS || kind == Kind.FOOD) && !isSwap && status == "active" && !paused

@Composable
fun rememberCart(uid: String): Map<String, Int> {
    val db = remember { FirebaseFirestore.getInstance() }
    var cart by remember(uid) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    DisposableEffect(uid) {
        val reg = db.collection("users").document(uid).addSnapshotListener { snap, err ->
            if (err == null) {
                val result = HashMap<String, Int>()
                val raw = snap?.get("cart")
                if (raw is Map<*, *>) {
                    for ((k, v) in raw) {
                        if (k is String && v is Number && v.toInt() > 0) result[k] = v.toInt()
                    }
                }
                cart = result
            }
        }
        onDispose { reg.remove() }
    }
    return cart
}

/** A quantity of 0 removes the item. */
fun setCartQty(db: FirebaseFirestore, uid: String, listingId: String, quantity: Int) {
    val ref = db.collection("users").document(uid)
    if (quantity <= 0) {
        ref.update(FieldPath.of("cart", listingId), FieldValue.delete())
    } else {
        val inner = HashMap<String, Any>()
        inner[listingId] = quantity
        val outer = HashMap<String, Any>()
        outer["cart"] = inner
        ref.set(outer, SetOptions.merge())
    }
}

fun clearCart(db: FirebaseFirestore, uid: String) {
    db.collection("users").document(uid).update("cart", FieldValue.delete())
}

private fun isAvailable(l: Listing, blockedIds: Set<String>): Boolean {
    if (l.status != "active" || l.paused) return false
    if (l.sellerId in blockedIds) return false
    if (l.hasStock && l.quantity <= 0) return false
    return true
}

private fun qtyFor(l: Listing, wanted: Int): Int {
    if (!l.hasStock) return 1
    val most = if (l.quantity < 1) 1 else l.quantity
    return wanted.coerceIn(1, most)
}

private fun lineTotal(l: Listing, qty: Int): Double = if (l.hasPrice) l.price * qty else 0.0

private fun sumTotal(items: List<Pair<Listing, Int>>): Double {
    var t = 0.0
    for (p in items) t += lineTotal(p.first, p.second)
    return t
}

/** The message a student sends a seller about what they want from them. */
fun cartMessage(items: List<Pair<Listing, Int>>, spotOverride: String? = null): String {
    val sb = StringBuilder()
    sb.append("Hi! I'd like to get ")
    sb.append(if (items.size == 1) "this" else "these")
    sb.append(" from you:\n")
    for (p in items.take(10)) {
        sb.append("\u2022 ")
        if (p.second > 1) sb.append(p.second).append(" \u00D7 ")
        sb.append(p.first.title.trim())
        sb.append(" (")
        sb.append(if (p.first.hasPrice) formatPrice(lineTotal(p.first, p.second)) else "free")
        sb.append(")\n")
    }
    val total = sumTotal(items)
    if (total > 0.0) sb.append("Total: ").append(formatPrice(total)).append("\n")
    sb.append("When can we meet")
    val spot = (spotOverride ?: items.first().first.location).trim()
    if (spot.isNotEmpty()) sb.append(" at ").append(spot)
    sb.append("?")
    return sb.toString()
}

@Composable
fun CartContent(
    cart: Map<String, Int>,
    blockedIds: Set<String>,
    onOpen: (Listing) -> Unit,
    onChangeQty: (String, Int) -> Unit,
    onClear: () -> Unit,
    onMessageSeller: (Listing, String) -> Unit,
    onBrowse: () -> Unit = {}
) {
    val db = remember { FirebaseFirestore.getInstance() }
    var found by remember { mutableStateOf<List<Listing>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val keys = cart.keys.sorted()

    LaunchedEffect(keys) {
        val out = ArrayList<Listing>()
        var bad = false
        for (chunk in keys.chunked(10)) {
            try {
                val snap = db.collection("listings").whereIn(FieldPath.documentId(), chunk).get().awaitTask()
                for (d in snap.documents) out.add(d.toListing())
            } catch (e: Exception) {
                bad = true
            }
        }
        found = out
        failed = bad
        loaded = true
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Your cart",
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (cart.isNotEmpty()) Chip("Clear all", false) { onClear() }
    }
    Spacer(Modifier.height(4.dp))
    Text("You pay the seller when you meet. Message them to arrange pickup.", fontSize = 13.sp, color = TextSecondary)
    Spacer(Modifier.height(14.dp))

    if (cart.isEmpty()) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("\uD83D\uDED2", fontSize = 54.sp)
            Spacer(Modifier.height(8.dp))
            Text("Your cart is empty", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
                "Tap the + on any item to add it here.",
                color = TextSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Browse listings", onBrowse, Modifier.fillMaxWidth())
        }
    } else if (!loaded) {
        Text("Loading your cart...", color = TextSecondary, fontSize = 14.sp)
    } else {
        CartBody(cart, found, failed, blockedIds, onOpen, onChangeQty, onMessageSeller)
    }
}

@Composable
private fun CartBody(
    cart: Map<String, Int>,
    found: List<Listing>,
    failed: Boolean,
    blockedIds: Set<String>,
    onOpen: (Listing) -> Unit,
    onChangeQty: (String, Int) -> Unit,
    onMessageSeller: (Listing, String) -> Unit
) {
    val rows = found.filter { cart.containsKey(it.id) }
    val ready = rows.filter { isAvailable(it, blockedIds) }
    val gone = rows.filter { !isAvailable(it, blockedIds) }
    val missing = if (failed) emptyList() else cart.keys.filter { id -> rows.none { it.id == id } }

    val sellerIds = ready.map { it.sellerId }.distinct()
    for (sid in sellerIds) {
        val items = ready.filter { it.sellerId == sid }
        val seller = items.first()
        val picked = items.map { Pair(it, qtyFor(it, cart[it.id] ?: 1)) }
        val subtotal = sumTotal(picked)
        var spot by remember(sid) { mutableStateOf(seller.location.trim()) }
        Column(
            Modifier.fillMaxWidth().padding(bottom = 14.dp).card(RoundedCornerShape(22.dp)).padding(12.dp)
        ) {
            Text("From " + seller.sellerName, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Spacer(Modifier.height(8.dp))
            for (p in picked) CartRow(p.first, p.second, true, onOpen, onChangeQty)
            Spacer(Modifier.height(4.dp))
            Text(
                if (subtotal > 0.0) "Subtotal " + formatPrice(subtotal) else "Free",
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Purple
            )
            Spacer(Modifier.height(10.dp))
            Text("Meet at", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val choices = (listOf(seller.location.trim()).filter { it.isNotEmpty() } + SPOTS).distinct()
                for (s in choices) Chip(s, s == spot) { spot = s }
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                "Message " + seller.sellerName.substringBefore(" "),
                { onMessageSeller(seller, cartMessage(picked, spot.ifBlank { null })) },
                Modifier.fillMaxWidth()
            )
        }
    }

    if (sellerIds.size > 1) {
        val all = ready.map { Pair(it, qtyFor(it, cart[it.id] ?: 1)) }
        val total = sumTotal(all)
        if (total > 0.0) {
            Text(
                "Total across sellers: " + formatPrice(total),
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextPrimary,
                modifier = Modifier.padding(bottom = 14.dp)
            )
        }
    }

    if (gone.isNotEmpty() || missing.isNotEmpty()) {
        Lbl("No longer available")
        Column(Modifier.fillMaxWidth().card(RoundedCornerShape(22.dp)).padding(12.dp)) {
            for (l in gone) CartRow(l, 1, false, onOpen, onChangeQty)
            for (id in missing) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("This listing was removed", fontSize = 14.sp, color = TextSecondary, modifier = Modifier.weight(1f))
                    Chip("Remove", false) { onChangeQty(id, 0) }
                }
            }
        }
    }
}

@Composable
private fun CartRow(
    l: Listing,
    qty: Int,
    available: Boolean,
    onOpen: (Listing) -> Unit,
    onChangeQty: (String, Int) -> Unit
) {
    val label = if (available) l.priceText(short = true) else if (l.status == "sold") closedWord(l.category) else "Unavailable"
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).alpha(if (available) 1f else 0.55f),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ListingImage(l, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).pressScale({ onOpen(l) }, 0.97f), 24.sp)
        Column(Modifier.weight(1f)) {
            Text(l.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Purple)
            if (available && l.priceDropped) Text("\u2193 Price dropped", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF16A34A))
            if (available && l.hasStock && l.quantity in 1..3) Text("Only " + l.quantity + " left", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Danger)
            if (available && l.hasStock && l.quantity > 1) {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "\u2212",
                        color = Purple,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.size(34.dp).pressScale({ onChangeQty(l.id, qty - 1) }, 0.9f).wrapContentSize(Alignment.Center)
                    )
                    Text(
                        qty.toString(),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary,
                        modifier = Modifier.widthIn(min = 22.dp),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        "+",
                        color = Purple,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.size(34.dp).pressScale({
                            if (qty < l.quantity) onChangeQty(l.id, qty + 1) else toast("Only " + l.quantity + " available")
                        }, 0.9f).wrapContentSize(Alignment.Center)
                    )
                }
            }
        }
        Text(
            "Remove",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextSecondary,
            modifier = Modifier.clip(CircleShape).background(CardBg).pressScale({ onChangeQty(l.id, 0) }, 0.95f).padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}
