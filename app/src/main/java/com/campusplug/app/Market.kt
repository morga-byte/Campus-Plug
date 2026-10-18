package com.campusplug.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.delay

private class HeroSlide(
    val title: String,
    val sub: String,
    val emoji: String,
    val c1: Color,
    val c2: Color,
    val button: String,
    val imageUrl: String?,
    val sponsored: Boolean,
    val onClick: () -> Unit
) {
    var tag: String = ""
    var endsAt: Long = 0L
}

/** Each advertiser gets one of these, picked from its id, so banners look different from each other. */
private val DealPalettes = listOf(
    Color(0xFFD81B3C) to Color(0xFF8F0F2A),
    Color(0xFFFF8A1F) to Color(0xFFE8590C),
    Color(0xFF7C5CE0) to Color(0xFF4B2BB5),
    Color(0xFF1E88E5) to Color(0xFF0B4FA3),
    Color(0xFF14935B) to Color(0xFF0A5C39),
    Color(0xFF2B2B33) to Color(0xFF0F0F14)
)

/** "Ends in 5h 20m", shown only when a deal is about to finish. */
private fun endsInText(endsAt: Long, now: Long): String? {
    if (endsAt <= 0L) return null
    val ms = endsAt - now
    if (ms <= 0L || ms > 3 * 86_400_000L) return null
    val d = ms / 86_400_000L
    val h = (ms / 3_600_000L) % 24
    val mins = (ms / 60_000L) % 60
    return when {
        d > 0L -> "Ends in ${d}d ${h}h"
        h > 0L -> "Ends in ${h}h ${mins}m"
        else -> "Ends in ${mins}m"
    }
}

@Composable
fun MarketScreen(
    campus: String,
    me: FirebaseUser,
    onSell: () -> Unit,
    onOpen: (Listing) -> Unit,
    onTheme: () -> Unit,
    onCampus: () -> Unit,
    onBell: () -> Unit,
    unreadCount: Int = 0,
    blockedIds: Set<String>,
    favoriteIds: Set<String>,
    onToggleFavorite: (Listing) -> Unit
) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = LocalContext.current
    var all by remember { mutableStateOf(emptyList<Listing>()) }
    var featuredRaw by remember { mutableStateOf(emptyList<Listing>()) }
    var deals by remember { mutableStateOf(emptyList<BrandDeal>()) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pageLimit by remember(campus) { mutableStateOf(40) }
    var fetched by remember { mutableStateOf(0) }
    var loaded by remember { mutableStateOf(false) }

    DisposableEffect(campus, pageLimit) {
        val reg = db.collection("listings")
            .whereArrayContains("visibleToUniversities", campus)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(pageLimit.toLong())
            .addSnapshotListener { snap, e ->
                loaded = true
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                fetched = snap?.size() ?: 0
                all = snap?.documents.orEmpty()
                    .map { it.toListing() }
                    .filter { it.status != "sold" && it.status != "removed" }
                    .sortedByDescending { it.createdAt }
            }
        onDispose { reg.remove() }
    }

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

    DisposableEffect(Unit) {
        val reg = db.collection("brandDeals")
            .whereEqualTo("active", true)
            .addSnapshotListener { snap, e ->
                if (e != null) return@addSnapshotListener
                deals = snap?.documents.orEmpty().map { it.toDeal() }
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
        .filter { it.isFeatured && it.status != "sold" && it.status != "removed" && it.sellerId !in blockedIds }
        .sortedByDescending { it.createdAt }
    val featuredIds = featuredNow.map { it.id }.toSet()
    val dealsNow = deals
        .filter { it.expiresAt > System.currentTimeMillis() && (it.campus == "ALL" || it.campus == campus) }
        .sortedByDescending { it.createdAt }
    val ordered = featuredNow.filter(matches) + visibleAll.filter { it.id !in featuredIds }.filter(matches)
    val rows = ordered.chunked(2)
    val filtering = category != null || query.isNotBlank()

    val slides = buildList {
        add(HeroSlide("Buy and sell on campus", "Post for free in under a minute.", "🛍️", Color(0xFFFFB27A), Color(0xFFFF6A13), "Post now", null, false, onSell).also { it.tag = "FREE TO POST" })
        dealsNow.forEach { d ->
            val (c1, c2) = DealPalettes[(d.id.hashCode() and 0x7fffffff) % DealPalettes.size]
            add(
                HeroSlide(
                    d.title,
                    listOf(d.sub, d.big).filter { it.isNotBlank() }.joinToString(" "),
                    "🎁", c1, c2,
                    d.button, d.imageUrl.ifBlank { null }, true
                ) { openLink(context, d.linkUrl) }.also { it.tag = "LIVE NOW"; it.endsAt = d.expiresAt }
            )
        }
        featuredNow.take(2).forEach { f ->
            add(
                HeroSlide(
                    f.title, formatPrice(f.price), categoryStyle(f.category).emoji,
                    Color(0xFFFFB347), Color(0xFFE8590C), "View", f.imageUrls.firstOrNull(), false
                ) { onOpen(f) }.also { it.tag = "HOT DEAL" }
            )
        }
        add(HeroSlide("Study notes under KSh 1,000", "Past papers and summaries.", "📚", Color(0xFF9EA3F0), Color(0xFF7C5CE0), "Browse", null, false) { category = "Books & Notes" }.also { it.tag = "STUDENT PICKS" })
        add(HeroSlide("Hungry between lectures?", "Snacks from campus vendors.", "🍩", Color(0xFFF59E0B), Color(0xFFEA580C), "Browse", null, false) { category = "Food" }.also { it.tag = "ON CAMPUS" })
    }

    val slideW = LocalConfiguration.current.screenWidthDp.dp - 56.dp
    val slidePx = with(LocalDensity.current) { (slideW + 12.dp).toPx() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 130.dp)
    ) {
        // Top bar: theme toggle, campus, bell
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EmojiCircle("◐", "Toggle dark mode", onTheme)
                Column(
                    Modifier.weight(1f).pressScale(onCampus, 0.97f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Your campus", fontSize = 12.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold)
                    Text(
                        "$campus ▾",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
                Box {
                    EmojiCircle("🔔", "Chats", onBell)
                    if (unreadCount > 0) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 2.dp, end = 2.dp)
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(HeartRed)
                        )
                    }
                }
            }
        }

        // Search
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 14.dp)
                    .card(RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🔍", fontSize = 16.sp)
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp),
                    cursorBrush = SolidColor(Purple),
                    modifier = Modifier.weight(1f).padding(vertical = 15.dp),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text("Search listings", color = TextSecondary, fontSize = 16.sp)
                            inner()
                        }
                    }
                )
            }
        }

        // Hero slider with dots
        item {
            val state = rememberLazyListState()
            val count = slides.size
            LaunchedEffect(count) {
                snapshotFlow { state.isScrollInProgress }.collect { scrolling ->
                    if (!scrolling && state.firstVisibleItemScrollOffset != 0) {
                        val i = state.firstVisibleItemIndex
                        val target = if (state.firstVisibleItemScrollOffset > slidePx / 2) i + 1 else i
                        state.animateScrollToItem(target.coerceIn(0, count - 1))
                    }
                }
            }
            LaunchedEffect(count) {
                while (count > 1) {
                    delay(5000)
                    if (!state.isScrollInProgress) {
                        state.animateScrollToItem((state.firstVisibleItemIndex + 1) % count)
                    }
                }
            }
            Column(Modifier.padding(top = 16.dp)) {
                LazyRow(
                    state = state,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(slides) { _, s -> HeroCard(s, Modifier.width(slideW)) }
                }
                val current = (
                    if (state.firstVisibleItemScrollOffset > slidePx / 2) state.firstVisibleItemIndex + 1
                    else state.firstVisibleItemIndex
                    ).coerceIn(0, count - 1)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    slides.indices.forEach { i ->
                        val w by animateDpAsState(if (i == current) 22.dp else 7.dp, label = "dot")
                        Box(
                            Modifier
                                .height(7.dp)
                                .width(w)
                                .clip(CircleShape)
                                .background(if (i == current) Purple else Border)
                        )
                    }
                }
            }
        }

        // Category circles
        item {
            LazyRow(
                modifier = Modifier.padding(top = 4.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    val a = allCategoryStyle()
                    CategoryCircle(a.emoji, "All", category == null, a.c1, a.c2) { category = null }
                }
                items(CATEGORIES) { c ->
                    val s = categoryStyle(c)
                    CategoryCircle(s.emoji, c.substringBefore(' '), category == c, s.c1, s.c2) {
                        category = if (category == c) null else c
                    }
                }
            }
        }

        if (!filtering && featuredNow.isNotEmpty()) {
            item { HotDealsShelf(featuredNow.take(10), onOpen) }
        }

        // Section header
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    category ?: "Fresh on campus",
                    modifier = Modifier.weight(1f),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
                Text(
                    "See all",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Purple,
                    modifier = Modifier.clickable { category = null; query = "" }
                )
            }
        }

        if (error != null) {
            item { ErrorNote(error!!, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        }

        if (!loaded && ordered.isEmpty()) {
            items(2) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SkeletonTile(Modifier.weight(1f))
                    SkeletonTile(Modifier.weight(1f))
                }
            }
        } else if (ordered.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 40.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("🔎", fontSize = 54.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (filtering) "No listings found" else "Nothing for sale yet",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (filtering) "Try another category or post this item yourself."
                        else "Post the first listing on your campus.",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(20.dp))
                    PrimaryButton("Post a listing", onSell, Modifier.fillMaxWidth())
                }
            }
        } else {
            itemsIndexed(rows, key = { _, r -> r.first().id }) { index, pair ->
                Entrance(index) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        pair.forEach { l ->
                            ListingTile(
                                l = l,
                                mine = l.sellerId == me.uid,
                                modifier = Modifier.weight(1f),
                                favorite = l.id in favoriteIds,
                                onToggleFavorite = { onToggleFavorite(l) },
                                featured = l.id in featuredIds,
                                onClick = { onOpen(l) }
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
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

@Composable
private fun HeroCard(s: HeroSlide, modifier: Modifier) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    val ends = endsInText(s.endsAt, now)
    val pulse by rememberInfiniteTransition().animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse)
    )
    val blend = lerp(s.c1, s.c2, 0.45f)
    val long = s.title.length > 26

    Box(
        modifier
            .height(210.dp)
            .pressScale(s.onClick, 0.98f)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(s.c1, s.c2)))
    ) {
        if (s.imageUrl != null) {
            RemoteImage(s.imageUrl, Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.55f), 700, 600)
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .fillMaxWidth(0.55f)
                    .background(Brush.horizontalGradient(listOf(blend, Color.Transparent)))
            )
        } else {
            Text(s.emoji, fontSize = 120.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 4.dp))
        }
        Column(
            Modifier.fillMaxHeight().fillMaxWidth(0.62f).padding(start = 20.dp, top = 16.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                if (s.tag.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .alpha(if (s.tag == "LIVE NOW") pulse else 1f)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                        Text(s.tag, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    s.title,
                    color = Color.White,
                    fontSize = if (long) 22.sp else 28.sp,
                    lineHeight = if (long) 25.sp else 31.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (s.sub.isNotBlank()) {
                    Text(
                        s.sub,
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    s.button + "  →",
                    color = s.c2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.clip(CircleShape).background(Color.White).padding(horizontal = 16.dp, vertical = 10.dp)
                )
                if (ends != null) {
                    Text(
                        ends,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(Color(0x33000000)).padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
        }
        if (s.sponsored) {
            Text(
                "Sponsored",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .clip(CircleShape)
                    .background(Color(0x55000000))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            )
        }
    }
}

/** An orange shelf of featured listings, like a "Recommended for you" strip. */
@Composable
private fun HotDealsShelf(items: List<Listing>, onOpen: (Listing) -> Unit) {
    Column(
        Modifier
            .padding(horizontal = 16.dp)
            .padding(top = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFFFF9A2E), Color(0xFFF2780C))))
            .padding(vertical = 16.dp)
    ) {
        Column(Modifier.padding(horizontal = 18.dp)) {
            Text("🔥 Hot deals", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text("Featured on your campus", color = Color.White.copy(alpha = 0.92f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(items, key = { it.id }) { l ->
                Column(
                    Modifier
                        .width(148.dp)
                        .pressScale({ onOpen(l) }, 0.97f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .padding(8.dp)
                ) {
                    Box {
                        ListingImage(l, Modifier.fillMaxWidth().height(118.dp).clip(RoundedCornerShape(14.dp)), 44.sp)
                        if (l.status == "active" && l.hasStock && l.quantity in 2..5) {
                            Text(
                                if (l.category == "Accommodation") "Only ${l.quantity} rooms left" else "Only ${l.quantity} left",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(6.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFD81B3C))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Text(
                        l.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF2A1B2E),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp)
                    )
                    Text(
                        formatPrice(l.price),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFEA580C),
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp)
                    )
                }
            }
        }
    }
}

/** Product tile: photo, heart badge, name, price and time, as in the design. */
@Composable
fun ListingTile(
    l: Listing,
    mine: Boolean,
    modifier: Modifier,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    featured: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier
            .pressScale(onClick, 0.97f)
            .card(RoundedCornerShape(24.dp))
            .padding(8.dp)
    ) {
        Box {
            ListingImage(l, Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(18.dp)), 52.sp)
            if (l.status == "sold") {
                Box(
                    Modifier.matchParentSize().clip(RoundedCornerShape(18.dp)).background(Color(0x8C140A14)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("SOLD", color = Color.White, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                }
            }
            HeartBadge(favorite, onToggleFavorite, Modifier.align(Alignment.TopEnd).padding(8.dp))
            if (l.status == "active" && l.hasStock && l.quantity > 1) {
                Text(
                    stockLabel(l.category, l.quantity),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xB3140A14))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
            if (featured) {
                Text(
                    "★ Featured",
                    fontSize = 10.sp,
                    color = Purple,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(CardBg)
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }
        Text(
            l.title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp)
        )
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                formatPrice(l.price),
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Purple,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.width(6.dp))
            Text(timeAgo(l.createdAt), fontSize = 13.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}
