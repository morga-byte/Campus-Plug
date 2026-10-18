package com.campusplug.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

val REPORT_REASONS = listOf(
    "Scam or fraud",
    "Prohibited item",
    "Spam or fake listing",
    "Wrong category or price",
    "Something else"
)

class BlockedUser(val id: String, val name: String)

fun submitReport(
    db: FirebaseFirestore,
    reporterId: String,
    listing: Listing,
    reason: String,
    onDone: (Boolean) -> Unit
) {
    val data = hashMapOf<String, Any>(
        "type" to "listing",
        "listingId" to listing.id,
        "listingTitle" to listing.title,
        "sellerId" to listing.sellerId,
        "sellerName" to listing.sellerName,
        "reporterId" to reporterId,
        "reason" to reason,
        "createdAt" to FieldValue.serverTimestamp()
    )
    db.collection("reports").add(data)
        .addOnSuccessListener { onDone(true) }
        .addOnFailureListener { onDone(false) }
}

fun blockUser(db: FirebaseFirestore, myUid: String, otherId: String, otherName: String) {
    db.collection("users").document(myUid).collection("blocked").document(otherId)
        .set(
            hashMapOf<String, Any>(
                "name" to otherName,
                "blockedAt" to FieldValue.serverTimestamp()
            )
        )
}

fun unblockUser(db: FirebaseFirestore, myUid: String, otherId: String) {
    db.collection("users").document(myUid).collection("blocked").document(otherId).delete()
}

@Composable
fun rememberBlocked(myUid: String): List<BlockedUser> {
    val db = remember { FirebaseFirestore.getInstance() }
    var list by remember(myUid) { mutableStateOf(emptyList<BlockedUser>()) }
    DisposableEffect(myUid) {
        val reg = db.collection("users").document(myUid).collection("blocked")
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                list = snap?.documents.orEmpty()
                    .map { BlockedUser(it.id, it.getString("name") ?: "Student") }
            }
        onDispose { reg.remove() }
    }
    return list
}

@Composable
fun ReportDialog(onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onSubmit(reason) }, enabled = reason.isNotBlank()) {
                Text("Send report", color = if (reason.isNotBlank()) Danger else TextSecondary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Report this listing") },
        text = {
            Column {
                REPORT_REASONS.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable { reason = r }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = reason == r, onClick = { reason = r })
                        Spacer(Modifier.width(8.dp))
                        Text(r, color = TextPrimary, fontSize = 15.sp)
                    }
                }
            }
        },
        containerColor = Surface2
    )
}
