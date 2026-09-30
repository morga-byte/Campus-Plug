package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

@Composable
fun MarketScreen(
    campus: String,
    me: FirebaseUser,
    onSell: () -> Unit,
    onOpen: (Listing) -> Unit,
    onProfile: () -> Unit,
    blockedIds: Set<String>
) {
    val db = remember { FirebaseFirestore.getInstance() }
    var all by remember { mutableStateOf(emptyList<Listing>()) }
    var featuredRaw by remember { mutableStateOf(emptyList<Listing>()) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pageLimit by remember(campus) { mutableStateOf(40) }
    var fetched by remember { mutableStateOf(0) }

    // Newest listings on this campus, one page at a time.
    DisposableEffect(campus, pageLimit) {
        val reg = db.collection("listings")
            .whereArrayContains("visibleToUniversities", campus)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(pageLimit.toLong())
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                fetched = snap?.size() ?: 0
                all = snap?.documents.orEmpty()
                    .map { it.toListing() }
                    .filter { it.status != "sold" }
                    .sortedByDescending { it.createdAt }
            }
        onDispose { reg.remove() }
    }

    // Featured listings. A single-field query, so no extra index is needed.
    DisposableEffect(campus) {
        val reg = db.collection("listings")
            .whereEqualTo("featured", true)
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                featuredRaw = snap?.documents.orEmpty()
                    .filter { d -> (d.get("visibleToUniversities") as? List<*>)?.contains(campus) == true }
                    .map { it.toListing() }
            }
        onDispose { reg.remove() }
    }

    val visibleAll = all.filter { it.sellerId !in blockedIds }
    val matches: (Listing) -> Boolean = { l ->
        (category == null || l.category == category) &&
            (query.isBlank() ||
                l.title.contains(query, ignoreCase = true) ||
                l.description.contains(query, ignoreCase = true))
    }
    val featuredNow = featuredRaw
        .filter { it.isFeatured && it.status != "sold" && it.sellerId !in blockedIds }
        .sortedByDescending { it.createdAt }
    val featuredIds = featuredNow.map { it.id }.toSet()
    val featuredShown = featuredNow.filter(matches)
    val regular = visibleAll.filter { it.id !in featuredIds }.filter(matches)
    val total = (visibleAll.map { it.id } + featuredIds).toSet().size
    val filtering = category != null || query.isNotBlank()

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    campus,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    letterSpacing = (-0.4).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (total == 1) "1 thing for sale" else "$total things for sale",
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.clip(CircleShape).clickable(onClick = onProfile)) {
                Avatar(me.displayName?.takeIf { it.isNotBlank() } ?: me.email ?: "?", 42.dp)
            }
        }

        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            placeholder = { Text("Search listings") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors()
        )

        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { Chip("All", category == null) { category = null } }
            items(CATEGORIES) { c ->
                Chip("${categoryStyle(c).emoji} $c", category == c) {
                    category = if (category == c) null else c
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (error != null) {
            Text(
                error!!,
                color = Danger,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }

        if (featuredShown.isEmpty() && regular.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp).padding(top = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(if (filtering) "🔍" else "🛍️", fontSize = 44.sp)
                Spacer(Modifier.height(12.dp))
                Text(
                    if (filtering) "No matches" else "Nothing for sale yet",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (filtering) "Try a different search or pick another category."
                    else "Post the first listing on your campus.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
                if (!filtering) {
                    Spacer(Modifier.height(20.dp))
                    PrimaryButton("Post a listing", onSell, Modifier.fillMaxWidth())
                }
            }
        } else {
            val rows = regular.chunked(2)
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (featuredShown.isNotEmpty()) {
                    item {
                        Column {
                            Text("Featured", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                items(featuredShown, key = { it.id }) { l ->
                                    ListingTile(l, l.sellerId == me.uid, Modifier.width(172.dp), true) { onOpen(l) }
                                }
                            }
                        }
                    }
                    if (regular.isNotEmpty()) {
                        item {
                            Text(
                                "Latest",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
                items(rows, key = { it.first().id }) { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { l ->
                            ListingTile(l, l.sellerId == me.uid, Modifier.weight(1f)) { onOpen(l) }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (fetched >= pageLimit) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Chip("Show more listings", false) { pageLimit += 40 }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListingTile(
    l: Listing,
    mine: Boolean,
    modifier: Modifier,
    featured: Boolean = false,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(Surface1)
            .border(1.dp, if (featured) Purple else GlassBorder, shape)
            .clickable(onClick = onClick)
    ) {
        Box {
            ListingImage(l, Modifier.fillMaxWidth().height(128.dp), 40.sp)
            PriceSticker(
                l.price,
                Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 10.dp)
            )
            if (featured) {
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Purple)
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Star, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Featured", fontSize = 11.sp, color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
            if (mine) {
                Text(
                    "Yours",
                    fontSize = 11.sp,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.4f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
        Column(Modifier.padding(12.dp)) {
            Text(
                l.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    firstName(l.sellerName).ifBlank { "Student" },
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(6.dp))
                Text(timeAgo(l.createdAt), fontSize = 12.sp, color = TextSecondary, maxLines = 1)
            }
        }
    }
}
