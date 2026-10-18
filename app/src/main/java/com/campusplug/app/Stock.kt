package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(Purple.copy(alpha = if (enabled) 0.16f else 0.06f))
            .pressScale({ if (enabled) onClick() }, 0.9f),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (enabled) Purple else TextSecondary
        )
    }
}

/**
 * Lets a seller change how many they have left. Going down to 0 closes the listing as sold out;
 * going up on a sold-out listing puts it back on sale with 1 in stock.
 */
@Composable
fun StockStepper(l: Listing, db: FirebaseFirestore) {
    if (!l.hasStock) return
    val ref = db.collection("listings").document(l.id)
    val shown = if (l.status == "sold") 0 else l.quantity
    Row(
        Modifier.padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StepButton("−", shown > 0) {
            val q = shown - 1
            val task = if (q <= 0) ref.update("quantity", 0, "status", "sold") else ref.update("quantity", q)
            task.addOnFailureListener { toast(it.message ?: "Couldn't update the stock.") }
            if (q <= 0) toast("None left. The listing is closed.")
        }
        Text(
            if (shown <= 0) (if (l.category == "Accommodation") "Full" else "Sold out") else stockLabel(l.category, shown),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (shown <= 0) Danger else TextPrimary
        )
        StepButton("+", shown < 999) {
            val q = shown + 1
            val task = if (l.status == "sold") ref.update("quantity", q, "status", "active") else ref.update("quantity", q)
            task.addOnFailureListener { toast(it.message ?: "Couldn't update the stock.") }
            if (l.status == "sold") toast("Back on sale")
        }
    }
}
