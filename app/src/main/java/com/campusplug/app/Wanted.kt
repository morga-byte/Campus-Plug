package com.campusplug.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

/** A student asking for something. Sellers who have it tap "I have this" and chat. */
data class Wanted(
    val id: String,
    val title: String,
    val budget: Long,
    val details: String,
    val campus: String,
    val userId: String,
    val userName: String,
    val createdAt: Long,
    val status: String
)

fun DocumentSnapshot.toWanted() = Wanted(
    id = id,
    title = getString("title") ?: "",
    budget = try { getLong("budget") ?: 0L } catch (e: Exception) { 0L },
    details = getString("details") ?: "",
    campus = getString("campus") ?: "",
    userId = getString("userId") ?: "",
    userName = getString("userName") ?: "Student",
    createdAt = try { millis("createdAt") } catch (e: Exception) { 0L },
    status = getString("status") ?: "open"
)

@Composable
fun WantedContent(
    user: FirebaseUser,
    campus: String,
    blockedIds: Set<String>,
    onChat: (Wanted) -> Unit
) {
    val db = remember { FirebaseFirestore.getInstance() }
    var items by remember { mutableStateOf(emptyList<Wanted>()) }
    var loaded by remember { mutableStateOf(false) }
    var showForm by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var budget by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var posting by remember { mutableStateOf(false) }

    DisposableEffect(campus) {
        val reg = db.collection("wanted")
            .whereEqualTo("campus", campus)
            .limit(100L)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    loaded = true
                    return@addSnapshotListener
                }
                items = snap?.documents.orEmpty().map { it.toWanted() }
                loaded = true
            }
        onDispose { reg.remove() }
    }

    fun post() {
        val t = title.trim()
        if (t.length < 3) {
            toast("Say what you're looking for")
            return
        }
        posting = true
        val data = hashMapOf<String, Any>(
            "title" to t,
            "budget" to (budget.toLongOrNull() ?: 0L),
            "details" to details.trim(),
            "campus" to campus,
            "userId" to user.uid,
            "userName" to (user.displayName?.takeIf { it.isNotBlank() } ?: "Student"),
            "status" to "open",
            "createdAt" to FieldValue.serverTimestamp()
        )
        db.collection("wanted").add(data)
            .addOnSuccessListener {
                posting = false
                showForm = false
                title = ""
                budget = ""
                details = ""
                toast("Request posted")
            }
            .addOnFailureListener {
                posting = false
                toast(it.message ?: "Couldn't post it. Try again.")
            }
    }

    val now = System.currentTimeMillis()
    val shown = items
        .filter { it.status == "open" && it.userId !in blockedIds }
        .filter { it.createdAt == 0L || now - it.createdAt < 30L * 86_400_000L }
        .sortedByDescending { if (it.createdAt == 0L) now else it.createdAt }

    SheetTitle("Wanted board")
    Spacer(Modifier.height(4.dp))
    Text(
        "Looking for something? Post it and students who have it will message you.",
        color = TextSecondary,
        fontSize = 14.sp
    )
    Spacer(Modifier.height(14.dp))

    if (!showForm) {
        PrimaryButton("Post a request", { showForm = true }, Modifier.fillMaxWidth())
    } else {
        Column(Modifier.fillMaxWidth().card(RoundedCornerShape(22.dp)).padding(14.dp)) {
            OutlinedTextField(
                value = title,
                onValueChange = { if (it.length <= 60) title = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("What do you need? e.g. Used mattress") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = budget,
                onValueChange = { v -> budget = v.filter { it.isDigit() }.take(7) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Budget in KSh (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = details,
                onValueChange = { if (it.length <= 200) details = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Details: size, condition, when you need it") },
                minLines = 2,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Post request", { post() }, Modifier.fillMaxWidth(), loading = posting)
            Spacer(Modifier.height(6.dp))
            GhostButton("Cancel", { showForm = false }, Modifier.fillMaxWidth())
        }
    }

    Spacer(Modifier.height(16.dp))
    if (loaded && shown.isEmpty()) {
        Text(
            "Nothing wanted on $campus yet. Be the first to post.",
            color = TextSecondary,
            fontSize = 14.sp
        )
    }
    shown.forEach { w ->
        val mine = w.userId == user.uid
        Column(Modifier.fillMaxWidth().card(RoundedCornerShape(22.dp)).padding(16.dp)) {
            Text(w.title, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, color = TextPrimary)
            Text(
                if (w.budget > 0L) "Budget " + formatPrice(w.budget.toDouble()) else "Any budget",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = Purple
            )
            if (w.details.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(w.details, fontSize = 14.sp, color = TextPrimary, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                (if (mine) "You" else w.userName) + if (w.createdAt > 0L) ", " + timeAgo(w.createdAt) else "",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            if (mine) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        PrimaryButton(
                            "Mark found",
                            {
                                db.collection("wanted").document(w.id).update("status", "found")
                                toast("Marked as found")
                            },
                            Modifier.fillMaxWidth()
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        GhostButton(
                            "Delete",
                            {
                                db.collection("wanted").document(w.id).delete()
                                toast("Request deleted")
                            },
                            Modifier.fillMaxWidth(),
                            Danger
                        )
                    }
                }
            } else {
                PrimaryButton("I have this", { onChat(w) }, Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
