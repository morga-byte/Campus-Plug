package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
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
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.launch
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun AccountScreen(auth: FirebaseAuth, user: FirebaseUser, campus: String, blocked: List<BlockedUser>) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(user.displayName ?: "") }
    var saved by remember { mutableStateOf(false) }
    var mine by remember { mutableStateOf(emptyList<Listing>()) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var showDeleteAccount by remember { mutableStateOf(false) }
    var deletingAccount by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }

    DisposableEffect(user.uid) {
        val reg = db.collection("listings")
            .whereEqualTo("sellerId", user.uid)
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                mine = snap?.documents.orEmpty()
                    .map { it.toListing() }
                    .sortedByDescending { it.createdAt }
            }
        onDispose { reg.remove() }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                val shape = RoundedCornerShape(20.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(Surface1)
                        .border(1.dp, GlassBorder, shape)
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(name.ifBlank { user.email ?: "?" }, 64.dp)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text(
                            name.ifBlank { "Add your name" },
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(user.email ?: "", fontSize = 13.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(campus, fontSize = 13.sp, color = PurpleLight, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; saved = false },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Your name") },
                    supportingText = { Text("Buyers and sellers see this in listings and chats.", color = TextSecondary) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors()
                )
                Spacer(Modifier.height(8.dp))
                PrimaryButton(
                    text = if (saved) "Saved" else "Save name",
                    enabled = name.isNotBlank() && !saved,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val req = UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()
                        user.updateProfile(req).addOnSuccessListener { saved = true }
                    }
                )
            }

            item {
                Text(
                    "Your listings",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            if (mine.isEmpty()) {
                item { Text("You haven't posted anything yet. Tap + to post your first listing.", color = TextSecondary, fontSize = 14.sp) }
            }

            items(mine, key = { it.id }) { l ->
                val shape = RoundedCornerShape(16.dp)
                val sold = l.status == "sold"
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(Surface1)
                        .border(1.dp, GlassBorder, shape),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ListingImage(l, Modifier.size(72.dp), 28.sp, 200, 200)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(
                            l.title,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sold) TextSecondary else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            formatPrice(l.price) + if (sold) "  (sold)" else "",
                            fontSize = 13.sp,
                            color = if (sold) TextSecondary else Amber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (!sold) {
                        TextButton(onClick = {
                            db.collection("listings").document(l.id).update("status", "sold")
                        }) { Text("Mark sold", color = PurpleLight, fontSize = 13.sp) }
                    }
                    IconButton(onClick = { deleteId = l.id }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete listing", tint = Danger)
                    }
                }
            }

            if (blocked.isNotEmpty()) {
                item {
                    Text(
                        "Blocked people",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
                items(blocked, key = { it.id }) { b ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(b.name, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(b.name, color = TextPrimary, modifier = Modifier.weight(1f))
                        TextButton(onClick = { unblockUser(db, user.uid, b.id) }) {
                            Text("Unblock", color = PurpleLight)
                        }
                    }
                }
            }

            item {
                Text(
                    "About and privacy",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
            item {
                val linkShape = RoundedCornerShape(14.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(linkShape)
                        .background(Surface1)
                        .border(1.dp, GlassBorder, linkShape)
                ) {
                    LinkRow("Privacy policy", false) { openLegal(context, "privacy.html") }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(GlassBorder))
                    LinkRow("Terms of use", false) { openLegal(context, "terms.html") }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(GlassBorder))
                    LinkRow("Delete account", true) { deleteError = null; showDeleteAccount = true }
                }
            }

            item {
                Spacer(Modifier.height(10.dp))
                val shape = RoundedCornerShape(14.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(shape)
                        .border(1.dp, Danger.copy(alpha = 0.5f), shape)
                        .clickable { auth.signOut() },
                    contentAlignment = Alignment.Center
                ) { Text("Log out", color = Danger, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Campus Plug",
                    fontSize = 12.sp,
                    color = TextSecondary,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (showDeleteAccount) {
            AlertDialog(
                onDismissRequest = { if (!deletingAccount) showDeleteAccount = false },
                confirmButton = {
                    TextButton(
                        enabled = !deletingAccount,
                        onClick = {
                            deletingAccount = true
                            deleteError = null
                            scope.launch {
                                try {
                                    deleteAccountData(db, user)
                                    user.delete().awaitTask()
                                    auth.signOut()
                                } catch (e: FirebaseAuthRecentLoginRequiredException) {
                                    deleteError = "For security, log out and sign back in, then delete your account again."
                                } catch (e: Exception) {
                                    deleteError = e.message ?: "Couldn't delete the account. Try again."
                                }
                                deletingAccount = false
                            }
                        }
                    ) { Text(if (deletingAccount) "Deleting..." else "Delete everything", color = Danger) }
                },
                dismissButton = {
                    TextButton(enabled = !deletingAccount, onClick = { showDeleteAccount = false }) { Text("Cancel") }
                },
                title = { Text("Delete your account?") },
                text = {
                    Column {
                        Text(
                            "This permanently deletes your listings, the messages you sent, your blocked list and your profile. " +
                                "People you chatted with will see \"Deleted user\". This can't be undone."
                        )
                        if (deleteError != null) {
                            Spacer(Modifier.height(10.dp))
                            Text(deleteError!!, color = Danger, fontSize = 13.sp)
                        }
                    }
                },
                containerColor = Surface2
            )
        }

        if (deleteId != null) {
            AlertDialog(
                onDismissRequest = { deleteId = null },
                confirmButton = {
                    TextButton(onClick = {
                        deleteId?.let { db.collection("listings").document(it).delete() }
                        deleteId = null
                    }) { Text("Delete listing", color = Danger) }
                },
                dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Keep it") } },
                title = { Text("Delete this listing?") },
                text = { Text("It will be removed for everyone. This can't be undone.") },
                containerColor = Surface2
            )
        }
    }
}

@Composable
private fun LinkRow(label: String, danger: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = if (danger) Danger else TextPrimary,
            fontSize = 15.sp
        )
        Text("\u203A", color = TextSecondary, fontSize = 20.sp)
    }
}
