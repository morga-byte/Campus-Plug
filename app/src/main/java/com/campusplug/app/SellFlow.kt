package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore

/**
 * The seller's "mark as sold" button in a chat. With more than one in stock it asks how many
 * this buyer took, so the listing keeps the rest. Kept out of ChatScreen on purpose: that
 * function is already huge and Android refuses to load it if it grows any more.
 */
@Composable
fun SellButton(l: Listing, convo: Conversation, me: String, other: String, onSold: (Listing) -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    var ask by remember { mutableStateOf(false) }
    var n by remember { mutableStateOf(1) }
    val multi = l.hasStock && l.quantity > 1

    Text(
        if (multi) "Record sale to $other" else if (l.kind == Kind.HOUSING) "Mark as taken by $other" else "Mark as sold to $other",
        color = OnBrand,
        fontSize = 14.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .padding(top = 10.dp)
            .heightIn(min = 44.dp)
            .pressScale({
                if (multi) {
                    n = 1
                    ask = true
                } else finishSale(db, me, convo, l, 1, onSold)
            }, 0.97f)
            .clip(CircleShape)
            .background(BrandBright)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    )

    if (ask) {
        val most = if (l.quantity < 1) 1 else l.quantity
        val pick = if (n > most) most else n
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("How many did $other buy?") },
            text = {
                Column {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "\u2212",
                            fontSize = 28.sp,
                            color = Purple,
                            modifier = Modifier.size(48.dp).pressScale({ if (n > 1) n = n - 1 }, 0.9f).wrapContentSize(Alignment.Center)
                        )
                        Text(
                            pick.toString(),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary,
                            modifier = Modifier.widthIn(min = 40.dp),
                            textAlign = TextAlign.Center
                        )
                        Text(
                            "+",
                            fontSize = 28.sp,
                            color = Purple,
                            modifier = Modifier.size(48.dp).pressScale({ if (n < most) n = n + 1 }, 0.9f).wrapContentSize(Alignment.Center)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (most - pick > 0) "" + (most - pick) + " will stay in stock." else "That was the last one. The listing will close.",
                        fontSize = 14.sp,
                        color = TextSecondary,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ask = false
                    finishSale(db, me, convo, l, pick, onSold)
                }) { Text("Confirm sale") }
            },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancel") } }
        )
    }
}

private fun finishSale(db: FirebaseFirestore, me: String, convo: Conversation, l: Listing, qty: Int, onSold: (Listing) -> Unit) {
    sellQuantity(db, l.id, convo.buyerId, qty) { ok, left ->
        if (ok) {
            onSold(l.copy(quantity = left, status = if (left == 0) "sold" else l.status, soldTo = convo.buyerId))
            recordSale(db, me, l, qty, convo.buyerId, convo.buyerName)
            toast(if (left == 0) "Sold. Nothing left in stock." else "Sold " + qty + ". " + left + " left in stock.")
        } else toast("Couldn't update it. Try again.")
    }
}
