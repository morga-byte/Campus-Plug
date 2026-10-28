package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

/** Saved listing ids live in the user's own profile document, so no new rules are needed. */
@Composable
fun rememberFavorites(uid: String): Set<String> {
    val db = remember { FirebaseFirestore.getInstance() }
    var ids by remember(uid) { mutableStateOf(emptySet<String>()) }
    DisposableEffect(uid) {
        val reg = db.collection("users").document(uid).addSnapshotListener { snap, e ->
            if (e != null) return@addSnapshotListener
            ids = (snap?.get("favorites") as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
        }
        onDispose { reg.remove() }
    }
    return ids
}

fun setFavorite(db: FirebaseFirestore, uid: String, listingId: String, save: Boolean) {
    val change = if (save) FieldValue.arrayUnion(listingId) else FieldValue.arrayRemove(listingId)
    db.collection("users").document(uid)
        .set(hashMapOf<String, Any>("favorites" to change), SetOptions.merge())
}

@Composable
fun SavedScreen(
    me: FirebaseUser,
    favoriteIds: Set<String>,
    blockedIds: Set<String>,
    onOpen: (Listing) -> Unit,
    onToggleFavorite: (Listing) -> Unit
) {
    val db = remember { FirebaseFirestore.getInstance() }
    var items by remember { mutableStateOf(emptyList<Listing>()) }

    LaunchedEffect(favoriteIds) {
        val out = mutableListOf<Listing>()
        for (chunk in favoriteIds.toList().chunked(10)) {
            try {
                val snap = db.collection("listings").whereIn(FieldPath.documentId(), chunk).get().awaitTask()
                out.addAll(snap.documents.map { it.toListing() })
            } catch (e: Exception) {
                // Skip a batch that fails; the rest still show.
            }
        }
        items = out
            .filter { it.status != "sold" && it.status != "removed" && !it.paused && it.sellerId !in blockedIds }
            .sortedByDescending { it.createdAt }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Saved", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        }
        if (items.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("🤍", fontSize = 54.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("Nothing saved yet", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Tap the heart on a listing to keep it here.",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(items, key = { it.id }) { l ->
                SavedRow(l, l.id in favoriteIds, { onToggleFavorite(l) }, { onOpen(l) })
            }
        }
    }
}

@Composable
private fun SavedRow(l: Listing, favorite: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressScale(onOpen, 0.98f).card(RoundedCornerShape(22.dp)).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ListingImage(l, Modifier.size(82.dp).clip(RoundedCornerShape(16.dp)), 30.sp)
        Column(Modifier.weight(1f)) {
            Text(l.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(l.priceText(short = true), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Purple, maxLines = 1)
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("\uD83D\uDCCD", fontSize = 11.sp)
                Spacer(Modifier.width(4.dp))
                Text(l.sellerCampus.ifBlank { l.location }, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(
            Modifier.height(82.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            HeartBadge(favorite, onToggle, Modifier, 32.dp)
            Text(
                "View",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier.clip(CircleShape).background(Purple).padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }
    }
}
