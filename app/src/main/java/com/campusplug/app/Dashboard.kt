package com.campusplug.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun DashboardContent(
    user: FirebaseUser,
    chatCounts: Map<String, Int>,
    onOpen: (Listing) -> Unit
) {
    val db = remember { FirebaseFirestore.getInstance() }
    var mine by remember { mutableStateOf(emptyList<Listing>()) }
    var loaded by remember { mutableStateOf(false) }

    DisposableEffect(user.uid) {
        val reg = db.collection("listings")
            .whereEqualTo("sellerId", user.uid)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    loaded = true
                    return@addSnapshotListener
                }
                mine = snap?.documents.orEmpty()
                    .map { it.toListing() }
                    .filter { it.status != "removed" }
                    .sortedByDescending { it.createdAt }
                loaded = true
            }
        onDispose { reg.remove() }
    }

    val active = mine.filter { it.status != "sold" }
    val sold = mine.filter { it.status == "sold" }
    val views = mine.sumOf { it.views }
    val saves = mine.sumOf { it.saves }
    val chats = mine.sumOf { chatCounts[it.id] ?: 0 }
    val earned = sold.sumOf { it.price }

    SheetTitle("Seller dashboard")
    Spacer(Modifier.height(4.dp))
    Text("How your listings are doing.", color = TextSecondary, fontSize = 14.sp)
    Spacer(Modifier.height(14.dp))

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DashStat(views.toString(), "Views")
        DashStat(saves.toString(), "Saves")
        DashStat(chats.toString(), "Chats")
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        DashStat(active.size.toString(), "Active")
        DashStat(sold.size.toString(), "Sold or taken")
    }
    if (sold.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Text(
            "Sold so far: " + formatPrice(earned),
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = Purple
        )
    }

    Spacer(Modifier.height(18.dp))
    Text("Active listings", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = TextPrimary)
    Spacer(Modifier.height(10.dp))

    if (loaded && active.isEmpty()) {
        Text("You have no active listings. Tap Post to add one.", color = TextSecondary, fontSize = 14.sp)
    }
    active.forEach { l ->
        val n = chatCounts[l.id] ?: 0
        val tip = when {
            n > 0 -> if (n == 1) "1 student is asking. Reply fast to close the sale." else "$n students are asking. Reply fast to close the sale."
            l.views >= 10 -> "People look but don't message. Try a lower price."
            l.saves >= 3 -> "${l.saves} students saved it. A price drop could tip them."
            l.views == 0 && l.saves == 0 -> "No activity yet. Featuring it puts it first on Home."
            else -> ""
        }
        ListRow(onClick = { onOpen(l) }) {
            ListingImage(l, Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)), 24.sp, 200, 200)
            Column(Modifier.weight(1f)) {
                Text(l.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    l.priceText() + (if (l.paused) ", paused" else "") + (if (l.isFeatured) ", featured" else ""),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = Purple
                )
                Text(
                    l.views.toString() + " views, " + l.saves + " saves, " + n + " chats",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                if (tip.isNotBlank()) {
                    Text(tip, fontSize = 12.sp, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun RowScope.DashStat(value: String, label: String) {
    Column(
        Modifier.weight(1f).card(RoundedCornerShape(20.dp)).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Purple)
        Text(label, fontSize = 12.sp, color = TextSecondary)
    }
}
