package com.campusplug.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale

data class Rating(
    val id: String,
    val raterId: String,
    val raterName: String,
    val stars: Int,
    val comment: String,
    val createdAt: Long
)

private val StarGold = Color(0xFFF59E0B)

private fun starsText(n: Int): String {
    val k = n.coerceIn(0, 5)
    return "★".repeat(k) + "☆".repeat(5 - k)
}

@Composable
private fun StarPicker(value: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in 1..5) {
            Text(
                if (i <= value) "★" else "☆",
                fontSize = 38.sp,
                color = if (i <= value) StarGold else TextSecondary,
                modifier = Modifier.pressScale({ onPick(i) }, 0.9f)
            )
        }
    }
}

/**
 * A seller's public page: name, badge, campus, rating, reviews, and what they have for sale.
 * Students who have chatted with this seller can leave (or change) one rating.
 */
@Composable
fun SellerProfileContent(
    sellerId: String,
    sellerName: String,
    campus: String,
    me: FirebaseUser,
    isAdmin: Boolean,
    chatWithSeller: String?,
    onBack: () -> Unit,
    onOpenListing: (Listing) -> Unit
) {
    val db = remember { FirebaseFirestore.getInstance() }
    val mine = sellerId == me.uid
    val verified = sellerId in LocalVerified.current
    var ratings by remember { mutableStateOf(emptyList<Rating>()) }
    var listings by remember { mutableStateOf(emptyList<Listing>()) }
    var editing by remember { mutableStateOf(false) }
    var stars by remember { mutableStateOf(0) }
    var comment by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    DisposableEffect(sellerId) {
        val r1 = db.collection("ratings").whereEqualTo("sellerId", sellerId).limit(100)
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                ratings = snap?.documents.orEmpty().map { d ->
                    Rating(
                        d.id,
                        d.getString("raterId") ?: "",
                        d.getString("raterName") ?: "Student",
                        (d.getLong("stars") ?: 0L).toInt(),
                        d.getString("comment") ?: "",
                        d.millis("createdAt")
                    )
                }.sortedByDescending { it.createdAt }
            }
        val r2 = db.collection("listings").whereEqualTo("sellerId", sellerId).limit(50)
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                listings = snap?.documents.orEmpty().map { it.toListing() }
            }
        onDispose { r1.remove(); r2.remove() }
    }

    val count = ratings.size
    val avg = if (count > 0) ratings.sumOf { it.stars }.toDouble() / count else 0.0
    val myRating = ratings.firstOrNull { it.raterId == me.uid }
    val forSale = listings.filter { it.status == "active" }.sortedByDescending { it.createdAt }
    val sold = listings.count { it.status == "sold" }
    val myName = me.displayName?.takeIf { it.isNotBlank() } ?: "Student"

    Text(
        "‹ Back",
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        color = PurpleLight,
        modifier = Modifier.pressScale(onBack, 0.95f).padding(bottom = 12.dp)
    )

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Avatar(sellerName, 64.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (mine) "$sellerName (you)" else sellerName,
                    modifier = Modifier.weight(1f, fill = false),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (verified) VerifiedMark(markSize = 20.dp)
            }
            if (campus.isNotBlank()) {
                Text(campus, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Purple, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    Spacer(Modifier.height(14.dp))

    SellerAbout(sellerId, mine)
    if (count == 0) {
        Text("No ratings yet", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "★ " + String.format(Locale.US, "%.1f", avg),
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = StarGold
            )
            Text(
                "$count rating" + (if (count == 1) "" else "s"),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary
            )
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip("${forSale.size} for sale", false) {}
        Chip("$sold sold", false) {}
    }

    if (!mine) {
        Lbl("Your rating")
        if (editing) {
            StarPicker(stars) { stars = it }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = comment,
                onValueChange = { if (it.length <= 200) comment = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("How did it go? (optional)") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                if (myRating == null) "Submit rating" else "Save rating",
                {
                    if (stars < 1) {
                        toast("Tap a star first")
                    } else {
                        saving = true
                        db.collection("ratings").document(sellerId + "_" + me.uid).set(
                            hashMapOf<String, Any>(
                                "sellerId" to sellerId,
                                "raterId" to me.uid,
                                "raterName" to myName,
                                "stars" to stars,
                                "comment" to comment.trim(),
                                "convoId" to (chatWithSeller ?: ""),
                                "createdAt" to FieldValue.serverTimestamp()
                            )
                        ).addOnSuccessListener {
                            saving = false
                            editing = false
                            toast("Thanks for rating!")
                        }.addOnFailureListener {
                            saving = false
                            toast(it.message ?: "Couldn't save your rating.")
                        }
                    }
                },
                Modifier.fillMaxWidth(),
                loading = saving
            )
            Spacer(Modifier.height(8.dp))
            GhostButton("Cancel", { editing = false }, Modifier.fillMaxWidth())
        } else {
            if (myRating != null) {
                Text(starsText(myRating.stars), fontSize = 22.sp, color = StarGold)
                if (myRating.comment.isNotBlank()) {
                    Text(myRating.comment, fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.height(10.dp))
            }
            if (chatWithSeller == null) {
                Text(
                    "Message this seller first, then you can rate them.",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            } else {
                PrimaryButton(
                    if (myRating == null) "Rate this seller" else "Edit your rating",
                    {
                        stars = myRating?.stars ?: 0
                        comment = myRating?.comment ?: ""
                        editing = true
                    },
                    Modifier.fillMaxWidth()
                )
            }
        }
    }

    Lbl("Reviews")
    if (ratings.isEmpty()) {
        Text("No reviews yet.", fontSize = 14.sp, color = TextSecondary)
    } else {
        ratings.take(20).forEach { r ->
            Column(Modifier.fillMaxWidth().padding(bottom = 10.dp).card(RoundedCornerShape(18.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        r.raterName,
                        modifier = Modifier.weight(1f),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(starsText(r.stars), fontSize = 14.sp, color = StarGold)
                }
                if (r.comment.isNotBlank()) {
                    Text(r.comment, fontSize = 14.sp, color = TextSecondary, modifier = Modifier.padding(top = 4.dp))
                }
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(timeAgo(r.createdAt).lowercase(), fontSize = 11.sp, color = TextSecondary, modifier = Modifier.weight(1f))
                    if (isAdmin) {
                        Text(
                            "Remove",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Danger,
                            modifier = Modifier.pressScale({
                                db.collection("ratings").document(r.id).delete()
                                    .addOnSuccessListener { toast("Review removed") }
                                    .addOnFailureListener { toast(it.message ?: "Couldn't remove it.") }
                            }, 0.95f)
                        )
                    }
                }
            }
        }
    }

    Lbl("For sale")
    if (forSale.isEmpty()) {
        Text("Nothing for sale right now.", fontSize = 14.sp, color = TextSecondary)
    } else {
        forSale.forEach { l ->
            ListRow(onClick = { onOpenListing(l) }, modifier = Modifier.padding(bottom = 10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(l.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(l.priceText(short = true), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Purple)
                }
                Text("›", color = TextSecondary, fontSize = 20.sp)
            }
        }
    }
}
