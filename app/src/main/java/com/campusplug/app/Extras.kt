package com.campusplug.app

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.util.Date

/** Listings the student opened recently, newest first. Kept on this phone only. */
object Recent {
    val ids = mutableStateListOf<String>()

    private fun prefs(c: Context) = c.getSharedPreferences("cp_recent", Context.MODE_PRIVATE)

    fun load(c: Context) {
        val saved = prefs(c).getString("ids", "").orEmpty().split(",").filter { it.isNotBlank() }
        ids.clear()
        ids.addAll(saved)
    }

    fun add(c: Context, id: String) {
        ids.remove(id)
        ids.add(0, id)
        while (ids.size > 12) ids.removeAt(ids.lastIndex)
        prefs(c).edit().putString("ids", ids.joinToString(",")).apply()
    }

    fun clear(c: Context) {
        ids.clear()
        prefs(c).edit().remove("ids").apply()
    }
}

/** True for 7 days after a seller lowers the price. */
val Listing.priceDropped: Boolean
    get() = oldPrice > price && priceDroppedAt > 0L &&
        System.currentTimeMillis() - priceDroppedAt < 7 * 86_400_000L

/** Marks a listing sold and remembers who bought it (when known) so they can rate the seller. */
fun markListingSold(db: FirebaseFirestore, listingId: String, soldTo: String, onDone: (Boolean) -> Unit) {
    val ref = db.collection("listings").document(listingId)
    val full = hashMapOf<String, Any>(
        "status" to "sold",
        "quantity" to 0,
        "soldAt" to Timestamp(Date())
    )
    if (soldTo.isNotBlank()) full["soldTo"] = soldTo
    ref.update(full)
        .addOnSuccessListener { onDone(true) }
        .addOnFailureListener {
            // Older database rules may not allow the extra fields. Still mark it sold.
            ref.update("status", "sold", "quantity", 0)
                .addOnSuccessListener { onDone(true) }
                .addOnFailureListener { onDone(false) }
        }
}

/** Changes the price. A lower price is remembered so saved-item badges and alerts can fire. */
fun changeListingPrice(db: FirebaseFirestore, l: Listing, newPrice: Double, onDone: (Boolean, Boolean) -> Unit) {
    val ref = db.collection("listings").document(l.id)
    val dropped = newPrice < l.price
    val full = hashMapOf<String, Any>("price" to newPrice)
    if (dropped) {
        full["oldPrice"] = l.price
        full["priceDroppedAt"] = Timestamp(Date())
    } else {
        full["oldPrice"] = FieldValue.delete()
        full["priceDroppedAt"] = FieldValue.delete()
    }
    ref.update(full)
        .addOnSuccessListener { onDone(true, dropped) }
        .addOnFailureListener {
            ref.update("price", newPrice)
                .addOnSuccessListener { onDone(true, dropped) }
                .addOnFailureListener { onDone(false, dropped) }
        }
}

/**
 * Compares saved listings with the price this phone last saw. Returns the ones that got cheaper.
 * The first time a listing is seen it is only remembered.
 */
suspend fun checkSavedPriceDrops(context: Context, db: FirebaseFirestore, ids: Set<String>): List<Listing> {
    val prefs = context.getSharedPreferences("cp_prices", Context.MODE_PRIVATE)
    val edit = prefs.edit()
    val drops = mutableListOf<Listing>()
    for (chunk in ids.toList().chunked(10)) {
        val snap = try {
            db.collection("listings").whereIn(FieldPath.documentId(), chunk).get().awaitTask()
        } catch (e: Exception) {
            continue
        }
        for (d in snap.documents) {
            val l = d.toListing()
            if (l.status == "sold" || l.status == "removed") continue
            val key = "p_" + l.id
            val last = prefs.getLong(key, -1L)
            val now = l.price.toLong()
            if (last >= 0L && now < last) drops.add(l)
            edit.putLong(key, now)
        }
    }
    edit.apply()
    return drops
}

// ---------------------------------------------------------------------------
// Chat photos travel as a normal message: the camera emoji, a space, then the https link.
const val IMG_PREFIX = "\uD83D\uDCF7 "

/** Short text for chat lists and notifications, so a photo link never shows as a long URL. */
fun previewText(t: String): String = if (t.startsWith(IMG_PREFIX)) "\uD83D\uDCF7 Photo" else voiceFix(t)

// ---------------------------------------------------------------------------
/** The last few things this student searched for. Kept on this phone only. */
object SearchHistory {
    val items = mutableStateListOf<String>()

    private fun prefs(c: Context) = c.getSharedPreferences("cp_search", Context.MODE_PRIVATE)

    fun load(c: Context) {
        val saved = prefs(c).getString("q", "").orEmpty().split("\n").filter { it.isNotBlank() }
        items.clear()
        items.addAll(saved)
    }

    fun add(c: Context, q: String) {
        val t = q.trim()
        if (t.length < 3) return
        items.removeAll { it.equals(t, ignoreCase = true) }
        items.add(0, t)
        while (items.size > 6) items.removeAt(items.lastIndex)
        prefs(c).edit().putString("q", items.joinToString("\n")).apply()
    }

    fun clear(c: Context) {
        items.clear()
        prefs(c).edit().remove("q").apply()
    }
}

// ---------------------------------------------------------------------------
/** Seller dashboard counters. Sent quietly; if the database rules don't allow it, nothing breaks. */
object ListingStats {
    private val seenThisRun = HashSet<String>()

    fun view(db: FirebaseFirestore, l: Listing, myUid: String) {
        if (l.sellerId == myUid || !seenThisRun.add(l.id)) return
        db.collection("listings").document(l.id).update("views", FieldValue.increment(1))
    }

    fun save(db: FirebaseFirestore, listingId: String) {
        db.collection("listings").document(listingId).update("saves", FieldValue.increment(1))
    }
}

// ---------------------------------------------------------------------------
/** Opens (or creates) a chat with the student who posted a Wanted request. */
fun startWantedChat(
    db: FirebaseFirestore,
    me: FirebaseUser,
    w: Wanted,
    onReady: (Conversation) -> Unit,
    onError: (String) -> Unit
) {
    val myName = me.displayName?.takeIf { it.isNotBlank() } ?: "Student"
    val convo = Conversation(
        id = "wanted_" + w.id + "_" + me.uid,
        listingId = "wanted_" + w.id,
        listingTitle = w.title,
        sellerId = w.userId,
        sellerName = w.userName,
        buyerId = me.uid,
        buyerName = myName
    )
    val data = hashMapOf<String, Any>(
        "listingId" to convo.listingId,
        "listingTitle" to convo.listingTitle,
        "sellerId" to convo.sellerId,
        "sellerName" to convo.sellerName,
        "buyerId" to convo.buyerId,
        "buyerName" to convo.buyerName,
        "participants" to listOf(convo.buyerId, convo.sellerId)
    )
    db.collection("conversations").document(convo.id)
        .set(data, SetOptions.merge())
        .addOnSuccessListener { onReady(convo) }
        .addOnFailureListener { onError(it.message ?: "Couldn't open the chat. Try again.") }
}

/** The photo link inside a chat message, or null if the message is plain text. */
fun chatImageUrl(text: String): String? =
    if (text.startsWith(IMG_PREFIX)) text.removePrefix(IMG_PREFIX).trim().takeIf { it.startsWith("https://") } else null

/** Sells [qty] of a listing to one buyer. The listing only closes when none are left. onDone(ok, left). */
fun sellQuantity(db: FirebaseFirestore, listingId: String, buyerId: String, qty: Int, onDone: (Boolean, Int) -> Unit) {
    val ref = db.collection("listings").document(listingId)
    db.runTransaction { tr ->
        val snap = tr.get(ref)
        val cur = (snap.getLong("quantity") ?: 1L).toInt()
        val left = if (cur - qty < 0) 0 else cur - qty
        val upd = hashMapOf<String, Any>("quantity" to left)
        if (left == 0) {
            upd["status"] = "sold"
            upd["soldAt"] = Timestamp(Date())
        }
        if (buyerId.isNotBlank()) upd["soldTo"] = buyerId
        tr.update(ref, upd)
        left
    }.addOnSuccessListener { onDone(true, it) }
        .addOnFailureListener { onDone(false, 0) }
}

/** One line in the seller's sales log, kept in their own profile: users/{uid}/sales. */
fun recordSale(db: FirebaseFirestore, sellerId: String, l: Listing, qty: Int, buyerId: String, buyerName: String) {
    val rec = hashMapOf<String, Any>(
        "listingId" to l.id,
        "title" to l.title,
        "qty" to qty,
        "unitPrice" to l.price,
        "total" to (if (l.hasPrice) l.price * qty else 0.0),
        "buyerId" to buyerId,
        "buyerName" to buyerName,
        "at" to Timestamp(Date())
    )
    db.collection("users").document(sellerId).collection("sales").add(rec)
}

/** Voice notes were removed. Old ones are stored as a mic emoji plus a link, so show a short label instead of the link. */
fun voiceFix(t: String): String =
    if (t.startsWith("\uD83C\uDFA4") && t.contains("http")) "\uD83C\uDFA4 Voice note (no longer supported)" else t
