package com.campusplug.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun MarketScreen(
    campus: String,
    me: FirebaseUser,
    onSell: () -> Unit,
    onMessage: (Listing) -> Unit
) {
    val db = remember { FirebaseFirestore.getInstance() }
    var all by remember { mutableStateOf(emptyList<Listing>()) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(campus) {
        val reg = db.collection("listings")
            .whereArrayContains("visibleToUniversities", campus)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                all = snap?.documents.orEmpty()
                    .filter { it.getString("status") != "sold" }
                    .map { it.toListing() }
                    .sortedByDescending { it.createdAt }
            }
        onDispose { reg.remove() }
    }

    val shown = all.filter { l ->
        (category == null || l.category == category) &&
            (query.isBlank() ||
                l.title.contains(query, ignoreCase = true) ||
                l.description.contains(query, ignoreCase = true))
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(14.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Campus Plug", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(campus, fontSize = 13.sp, color = TextSecondary)
            }
            Button(
                onClick = onSell,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Purple)
            ) { Text("+ Sell") }
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Search listings") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = fieldColors()
        )

        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Chip("All", category == null) { category = null } }
            items(CATEGORIES) { c -> Chip(c, category == c) { category = c } }
        }

        Spacer(Modifier.height(12.dp))
        if (error != null) {
            Text(error!!, color = Color(0xFFFF7777), fontSize = 13.sp)
        }

        if (shown.isEmpty()) {
            Text(
                "Nothing here yet.\nBe the first to sell something!",
                color = TextSecondary
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(shown, key = { it.id }) { l ->
                    ListingCard(
                        l = l,
                        mine = l.sellerId == me.uid,
                        onMessage = { onMessage(l) },
                        onSold = {
                            db.collection("listings").document(l.id).update("status", "sold")
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ListingCard(
    l: Listing,
    mine: Boolean,
    onMessage: () -> Unit,
    onSold: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(l.category.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PurpleLight)
            Spacer(Modifier.height(4.dp))
            Text(l.title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text(
                "KSh " + "%,.0f".format(l.price),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = PurpleLight
            )
            if (l.description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(l.description, fontSize = 14.sp, color = TextSecondary)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Seller: ${l.sellerName}" + if (l.location.isNotBlank()) "  •  ${l.location}" else "",
                fontSize = 12.sp,
                color = TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            if (mine) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Your listing", color = TextSecondary, fontSize = 13.sp)
                    TextButton(onClick = onSold) { Text("Mark sold", color = PurpleLight) }
                }
            } else {
                Button(
                    onClick = onMessage,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Purple)
                ) { Text("Message seller") }
            }
        }
    }
}
