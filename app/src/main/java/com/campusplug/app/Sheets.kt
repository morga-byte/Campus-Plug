package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private val REPORT_CHOICES = listOf("Scam or fraud", "Fake or spam listing", "Prohibited item", "Something else")

@Composable
fun SheetTitle(text: String) {
    Text(text, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
}

@Composable
fun ReportContent(listing: Listing, user: FirebaseUser, onClose: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    SheetTitle("Why are you reporting this?")
    Spacer(Modifier.height(14.dp))
    REPORT_CHOICES.forEach { reason ->
        ListRow(onClick = {
            submitReport(db, user.uid, listing, reason) { ok ->
                toast(if (ok) "Report sent. Thanks for helping." else "Couldn't send the report. Try again.")
            }
            onClose()
        }) {
            Text(reason, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
fun EditNameContent(user: FirebaseUser, onClose: () -> Unit) {
    var name by remember { mutableStateOf(user.displayName ?: "") }
    SheetTitle("Your name")
    Text(
        "Buyers and sellers see this on listings and in chats.",
        modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
        fontSize = 14.sp,
        color = TextSecondary
    )
    OutlinedTextField(
        value = name,
        onValueChange = { if (it.length <= 40) name = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Your name") },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )
    Spacer(Modifier.height(16.dp))
    PrimaryButton("Save name", {
        val clean = name.trim()
        if (clean.isBlank()) {
            toast("Type your name first")
        } else {
            val req = UserProfileChangeRequest.Builder().setDisplayName(clean).build()
            user.updateProfile(req)
                .addOnSuccessListener { toast("Name saved") }
                .addOnFailureListener { toast(it.message ?: "Couldn't save the name.") }
            onClose()
        }
    }, Modifier.fillMaxWidth())
}

@Composable
fun YourListingsContent(user: FirebaseUser) {
    val db = remember { FirebaseFirestore.getInstance() }
    var mine by remember { mutableStateOf(emptyList<Listing>()) }
    var deleteId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(user.uid) {
        val reg = db.collection("listings")
            .whereEqualTo("sellerId", user.uid)
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                mine = snap?.documents.orEmpty().map { it.toListing() }.sortedByDescending { it.createdAt }
            }
        onDispose { reg.remove() }
    }

    SheetTitle("Your listings")
    Spacer(Modifier.height(14.dp))
    if (mine.isEmpty()) {
        Text("You haven't posted anything yet. Tap Post to add your first listing.", color = TextSecondary, fontSize = 14.sp)
    }
    mine.forEach { l ->
        Row(
            Modifier.fillMaxWidth().card(RoundedCornerShape(22.dp)).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ListingImage(l, Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)), 24.sp, 200, 200)
            Column(Modifier.weight(1f)) {
                Text(l.title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    l.priceText() + when {
                        l.status == "sold" -> ", " + closedWord(l.category).lowercase()
                        l.status == "removed" -> ", removed"
                        l.paused -> ", paused"
                        else -> ""
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
                if (l.status != "removed") StockStepper(l, db)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (l.status == "active" && l.isService) {
                    Text(
                        if (l.paused) "Resume" else "Pause",
                        color = Purple,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            db.collection("listings").document(l.id).update("paused", !l.paused)
                            toast(if (l.paused) "Back on Home" else "Paused. Hidden from Home")
                        }
                    )
                } else if (l.status == "active") {
                    Text(
                        closeActionLabel(l.category, all = l.hasStock && l.quantity > 1).replace("Mark as ", "Mark "),
                        color = Purple,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            db.collection("listings").document(l.id).update("status", "sold", "quantity", 0)
                            toast("Marked as " + closedWord(l.category).lowercase())
                        }
                    )
                }
                if (l.status == "sold") {
                    Text(
                        "Relist",
                        color = Purple,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            relistListing(db, user, l, l.sellerCampus, false) { ok, msg ->
                                toast(if (ok) "Relisted. It's live again." else msg)
                            }
                        }
                    )
                }
                Text(
                    "Delete",
                    color = Danger,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { deleteId = l.id }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
    }

    if (deleteId != null) {
        AlertDialog(
            onDismissRequest = { deleteId = null },
            confirmButton = {
                TextButton(onClick = {
                    deleteId?.let { db.collection("listings").document(it).delete() }
                    deleteId = null
                    toast("Listing deleted")
                }) { Text("Delete listing", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Keep it") } },
            title = { Text("Delete this listing?") },
            text = { Text("It will be removed for everyone. This can't be undone.") },
            containerColor = Surface1
        )
    }
}

@Composable
fun BlockedContent(user: FirebaseUser, blocked: List<BlockedUser>) {
    val db = remember { FirebaseFirestore.getInstance() }
    SheetTitle("Blocked people")
    Spacer(Modifier.height(14.dp))
    if (blocked.isEmpty()) {
        Text("You haven't blocked anyone.", color = TextSecondary, fontSize = 14.sp)
    }
    blocked.forEach { b ->
        Row(
            Modifier.fillMaxWidth().card(RoundedCornerShape(22.dp)).padding(13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(b.name, 44.dp)
            Text(b.name, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
            Chip("Unblock", false) {
                unblockUser(db, user.uid, b.id)
                toast("${b.name} unblocked")
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
fun AboutContent() {
    val context = LocalContext.current
    SheetTitle("About and privacy")
    Spacer(Modifier.height(14.dp))
    ListRow(onClick = { openLegal(context, "privacy.html") }) {
        Text("🔒", fontSize = 22.sp)
        Text("Privacy policy", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
        Text("›", color = TextSecondary, fontSize = 20.sp)
    }
    Spacer(Modifier.height(10.dp))
    ListRow(onClick = { openLegal(context, "terms.html") }) {
        Text("📄", fontSize = 22.sp)
        Text("Terms of use", modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
        Text("›", color = TextSecondary, fontSize = 20.sp)
    }
    Spacer(Modifier.height(16.dp))
    Text("Campus Plug, $BUILD_LABEL", fontSize = 12.sp, color = TextSecondary)
}

@Composable
fun DeleteAccountContent(auth: FirebaseAuth, user: FirebaseUser, onClose: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }

    SheetTitle("Delete your account?")
    Text(
        "Your listings and chats will be removed. This can't be undone.",
        modifier = Modifier.padding(top = 6.dp, bottom = 18.dp),
        fontSize = 15.sp,
        color = TextSecondary
    )
    DangerButton("Delete account", {
        deleting = true
        scope.launch {
            try {
                deleteAccountData(db, user)
                user.delete().awaitTask()
                auth.signOut()
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                toast("For security, log out, sign back in, then try again.")
            } catch (e: Exception) {
                toast(e.message ?: "Couldn't delete the account.")
            }
            deleting = false
        }
    }, Modifier.fillMaxWidth(), loading = deleting)
    Spacer(Modifier.height(12.dp))
    GhostButton("Keep my account", { if (!deleting) onClose() }, Modifier.fillMaxWidth())
}
