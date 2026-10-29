package com.campusplug.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    var brand: String = ""
    var small: String = ""
    var big: String = ""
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
    onToggleFavorite: (Listing) -> Unit,
    onWanted: () -> Unit = {},
    cartIds: Set<String> = emptySet(),
    cartCount: Int = 0,
    onToggleCart: (Listing) -> Unit = {},
    onCart: () -> Unit = {}
) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = LocalContext.current
    var all by remember { mutableStateOf(emptyList<Listing>()) }
    var featuredRaw by remember { mutableStateOf(emptyList<Listing>()) }
    var deals by remember { mutableStateOf(emptyList<BrandDeal>()) }
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) }
    var dealFilter by remember { mutableStateOf<String?>(null) } // null = all, DEAL_FREE, DEAL_SWAP
    var sort by remember { mutableStateOf(0) } // 0 newest, 1 cheapest first, 2 priciest first
    var minPrice by remember { mutableStateOf("") }
    var maxPrice by remember { mutableStateOf("") }
    var filterOpen by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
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
                    // Sold items stay for 24 hours with a SOLD badge, so buyers stop asking.
                    .filter {
                        it.status != "removed" && !it.paused &&
                            (it.status != "sold" || (it.soldAt > 0L && System.currentTimeMillis() - it.soldAt < 86_400_000L))
                    }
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
    val lowPrice = minPrice.toLongOrNull()
    val highPrice = maxPrice.toLongOrNull()
    val matches: (Listing) -> Boolean = { l ->
        (lowPrice == null || l.price >= lowPrice) &&
            (highPrice == null || l.price <= highPrice) &&
            (category == null || l.category == category) &&
            (dealFilter == null || l.dealType == dealFilter) &&
            (query.isBlank() ||
                l.title.contains(query, ignoreCase = true) ||
                l.description.contains(query, ignoreCase = true))
    }
    val featuredNow = featuredRaw
        .filter { it.isFeatured && it.status != "sold" && it.status != "removed" && !it.paused && it.sellerId !in blockedIds }
        // Most recently featured first, then newest listing.
        .sortedWith(compareByDescending<Listing> { it.featuredAt }.thenByDescending { it.createdAt })
    val featuredIds = featuredNow.map { it.id }.toSet()
    val dealsNow = deals
        .filter { it.expiresAt > System.currentTimeMillis() && (it.campus == "ALL" || it.campus == campus) }
        .sortedByDescending { it.createdAt }
    val baseOrder = featuredNow.filter(matches) +
        visibleAll.filter { it.id !in featuredIds }.filter(matches).sortedBy { it.status == "sold" }
    val ordered = when (sort) {
        1 -> baseOrder.sortedWith(compareBy<Listing> { it.status == "sold" }.thenBy { it.price })
        2 -> baseOrder.sortedWith(compareBy<Listing> { it.status == "sold" }.thenByDescending { it.price })
        else -> baseOrder
    }
    val activeFilters = (if (sort != 0) 1 else 0) + (if (lowPrice != null || highPrice != null) 1 else 0)
    val rows = ordered.chunked(2)

    // Recently viewed: ids live on this phone, listings are fetched fresh.
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    var recentItems by remember { mutableStateOf(emptyList<Listing>()) }
    val recentKey = Recent.ids.toList()
    LaunchedEffect(recentKey) {
        if (recentKey.isEmpty()) {
            recentItems = emptyList()
            return@LaunchedEffect
        }
        val found = mutableMapOf<String, Listing>()
        for (chunk in recentKey.chunked(10)) {
            try {
                val snap = db.collection("listings")
                    .whereIn(com.google.firebase.firestore.FieldPath.documentId(), chunk).get().awaitTask()
                snap.documents.forEach { found[it.id] = it.toListing() }
            } catch (e: Exception) { }
        }
        recentItems = recentKey.mapNotNull { found[it] }
    }
    val recentShown = recentItems.filter { it.status != "sold" && it.status != "removed" && !it.paused && it.sellerId !in blockedIds }
    val filtering = category != null || dealFilter != null || query.isNotBlank() || activeFilters > 0

    LaunchedEffect(Unit) { SearchHistory.load(context) }
    // Remember a search once the student pauses typing.
    LaunchedEffect(query) {
        if (query.trim().length >= 3) {
            delay(1500)
            SearchHistory.add(context, query)
        }
    }

    if (filterOpen) {
        AlertDialog(
            onDismissRequest = { filterOpen = false },
            confirmButton = { TextButton(onClick = { filterOpen = false }) { Text("Done") } },
            dismissButton = {
                TextButton(onClick = { sort = 0; minPrice = ""; maxPrice = ""; filterOpen = false }) { Text("Reset") }
            },
            title = { Text("Sort and filter") },
            text = {
                Column {
                    Text("Sort by", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Chip("Newest", sort == 0) { sort = 0 }
                        Chip("Cheapest first", sort == 1) { sort = 1 }
                        Chip("Priciest first", sort == 2) { sort = 2 }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("Price range (KSh)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = minPrice,
                            onValueChange = { v -> minPrice = v.filter { it.isDigit() }.take(7) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = { Text("Min") },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                            ),
                            shape = RoundedCornerShape(18.dp)
                        )
                        OutlinedTextField(
                            value = maxPrice,
                            onValueChange = { v -> maxPrice = v.filter { it.isDigit() }.take(7) },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = { Text("Max") },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                            ),
                            shape = RoundedCornerShape(18.dp)
                        )
                    }
                }
            },
            containerColor = Surface1
        )
    }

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
                ) { openLink(context, d.linkUrl) }.also { it.tag = "LIVE NOW"; it.endsAt = d.expiresAt; it.brand = d.brand; it.small = d.sub; it.big = d.big }
            )
        }
        featuredNow.take(2).forEach { f ->
            add(
                HeroSlide(
                    f.title, f.priceText(short = true), categoryStyle(f.category).emoji,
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
        // Header: avatar, greeting + campus, bell
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val fn = firstName(me.displayName)
                Avatar(fn.ifBlank { "Student" }, 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).pressScale(onCampus, 0.98f)) {
                    Text(
                        if (fn.isBlank()) "Hey there" else "Hey, $fn",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF4ADE80)))
                        Spacer(Modifier.width(6.dp))
                        Text(campus, fontSize = 13.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("  \u2304", fontSize = 13.sp, color = TextSecondary)
                    }
                }
                Box(
                    Modifier
                        .size(44.dp)
                        .pressScale(onCart, 0.92f)
                        .card(CircleShape)
                        .semantics { contentDescription = "Cart" },
                    contentAlignment = Alignment.Center
                ) {
                    Text("\uD83D\uDED2", fontSize = 20.sp)
                    if (cartCount > 0) {
                        Text(
                            if (cartCount > 9) "9+" else cartCount.toString(),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 2.dp, end = 0.dp)
                                .clip(CircleShape)
                                .background(HeartRed)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(44.dp)
                        .pressScale(onBell, 0.92f)
                        .card(CircleShape)
                        .semantics { contentDescription = "Chats" },
                    contentAlignment = Alignment.Center
                ) {
                    NavGlyph(NavIcon.Bell, TextPrimary, false, 22.dp)
                    if (unreadCount > 0) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(9.dp)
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
                    .card(RoundedCornerShape(26.dp))
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavGlyph(NavIcon.Search, TextSecondary, false, 20.dp)
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(Purple),
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 15.dp)
                        .onFocusChanged { searchFocused = it.isFocused },
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) Text("Search items, categories, sellers", color = TextSecondary, fontSize = 15.sp, maxLines = 1)
                            inner()
                        }
                    }
                )
                Text(
                    if (activeFilters > 0) "Filters ($activeFilters)" else "Filters",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (activeFilters > 0) OnBrand else TextPrimary,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .heightIn(min = 40.dp)
                        .pressScale({ filterOpen = true }, 0.95f)
                        .clip(CircleShape)
                        .background(if (activeFilters > 0) BrandBright else Brush.linearGradient(listOf(Color(0x1FFFFFFF), Color(0x1FFFFFFF))))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .wrapContentSize(Alignment.Center)
                )
            }
        }

        // Recent searches, shown while the search box is focused and empty
        if (searchFocused && query.isEmpty() && SearchHistory.items.isNotEmpty()) {
            item {
                LazyRow(
                    modifier = Modifier.padding(top = 10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SearchHistory.items.toList()) { q -> Chip(q, false) { query = q } }
                    item { Chip("Clear", false) { SearchHistory.clear(context) } }
                }
            }
        }

        // Wanted board entry
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 14.dp)
                    .pressScale(onWanted, 0.98f)
                    .card(RoundedCornerShape(22.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Wanted board", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = TextPrimary)
                    Text("Can't find it? Post what you need, or see what students want.", fontSize = 12.sp, color = TextSecondary)
                }
                Text("\u203A", fontSize = 26.sp, color = TextSecondary)
            }
        }

        // Hero slider: brand deals, hot deals and tips, with dots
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

        // Shop by Category
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Shop by Category", modifier = Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                Text(
                    "View all",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Purple,
                    modifier = Modifier.clickable { category = null; query = "" }
                )
            }
            LazyRow(
                modifier = Modifier.padding(top = 2.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item { Chip("All", category == null && dealFilter == null) { category = null; dealFilter = null } }
                item { Chip("\uD83C\uDF81 Free", dealFilter == DEAL_FREE) { dealFilter = if (dealFilter == DEAL_FREE) null else DEAL_FREE } }
                item { Chip("\uD83D\uDD04 Swap", dealFilter == DEAL_SWAP) { dealFilter = if (dealFilter == DEAL_SWAP) null else DEAL_SWAP } }
                items(CATEGORIES) { c ->
                    Chip(c, category == c) { category = if (category == c) null else c }
                }
            }
        }

        // Recently viewed shelf
        if (!filtering && recentShown.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = 18.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Recently viewed",
                            modifier = Modifier.weight(1f),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary
                        )
                        Text(
                            "Clear",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Purple,
                            modifier = Modifier.clickable { Recent.clear(appCtx) }.padding(8.dp)
                        )
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(recentShown) { l ->
                            Column(Modifier.width(124.dp).pressScale({ onOpen(l) }, 0.97f)) {
                                ListingImage(l, Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(18.dp)), 32.sp, 300, 300)
                                Text(
                                    l.title,
                                    modifier = Modifier.padding(top = 6.dp),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(l.priceText(short = true), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Purple)
                            }
                        }
                    }
                }
            }
        }

        // Section header
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    category ?: "Recently Added",
                    modifier = Modifier.weight(1f),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary
                )
                Text(
                    "View all",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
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
                                inCart = l.id in cartIds,
                                onToggleCart = if (l.canCart && l.sellerId != me.uid) ({ onToggleCart(l) }) else null,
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
    val fancy = s.sponsored && s.big.isNotBlank()
    val fx = rememberInfiniteTransition()
    val shine by fx.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, delayMillis = 1400, easing = LinearEasing), RepeatMode.Restart)
    )
    val nudge by fx.animateFloat(
        initialValue = 0f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse)
    )

    Box(
        modifier
            .height(165.dp)
            .pressScale(s.onClick, 0.98f)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(s.c1, s.c2)))
            .then(
                if (fancy) Modifier.drawBehind {
                    // Soft bubbles for depth, then a light sweep that glides across the card.
                    drawCircle(Color(0x22FFFFFF), radius = size.height * 0.55f, center = androidx.compose.ui.geometry.Offset(size.width * 0.92f, size.height * 0.1f))
                    drawCircle(Color(0x1AFFFFFF), radius = size.height * 0.32f, center = androidx.compose.ui.geometry.Offset(size.width * 0.62f, size.height * 1.0f))
                    val x = size.width * (-0.4f + 1.8f * shine)
                    drawRect(
                        brush = Brush.linearGradient(
                            listOf(Color.Transparent, Color(0x40FFFFFF), Color.Transparent),
                            start = androidx.compose.ui.geometry.Offset(x, 0f),
                            end = androidx.compose.ui.geometry.Offset(x + size.width * 0.3f, size.height * 0.5f)
                        )
                    )
                } else Modifier
            )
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
            Text(s.emoji, fontSize = 80.sp, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 4.dp))
        }
        Column(
            Modifier.fillMaxHeight().fillMaxWidth(0.62f).padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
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
                        Text(s.tag, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
                    }
                    Spacer(Modifier.height(3.dp))
                }
                if (fancy) {
                    val shadow = androidx.compose.ui.graphics.Shadow(Color(0x66000000), androidx.compose.ui.geometry.Offset(0f, 4f), 10f)
                    if (s.brand.isNotBlank()) {
                        Text(
                            s.brand.uppercase(),
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (s.small.isNotBlank()) {
                        Text(s.small, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        s.big,
                        color = Color.White,
                        fontSize = if (s.big.length > 9) 22.sp else 30.sp,
                        lineHeight = if (s.big.length > 9) 24.sp else 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = androidx.compose.ui.text.TextStyle(shadow = shadow)
                    )
                    Text(
                        s.title,
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                    s.title,
                    color = Color.White,
                    fontSize = if (long) 17.sp else 21.sp,
                    lineHeight = if (long) 20.sp else 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (s.sub.isNotBlank()) {
                    Text(
                        s.sub,
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    Modifier
                        .heightIn(min = 36.dp)
                        .clip(CircleShape)
                        .background(if (fancy) Color(0xFFFFE08A) else Color.White)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        s.button,
                        color = if (fancy) OnBrand else s.c2,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "  →",
                        color = if (fancy) OnBrand else s.c2,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.offset(x = if (fancy) nudge.dp else 0.dp)
                    )
                }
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
                        l.priceText(short = true),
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
    inCart: Boolean = false,
    onToggleCart: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Column(
        modifier
            .pressScale(onClick, 0.97f)
            .card(RoundedCornerShape(22.dp))
            .padding(8.dp)
    ) {
        Box {
            ListingImage(l, Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(16.dp)), 44.sp)
            Text(
                l.priceText(short = true),
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold,
                color = OnBrand,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(BrandBright)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
            if (featured && l.status != "sold") {
                Text(
                    "\u2605 Featured",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = OnBrand,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFFE08A))
                        .border(1.dp, Color(0xB3FFFFFF), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            if (l.priceDropped && l.status != "sold") {
                Text(
                    "\u2193 Price dropped",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = OnBrand,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 8.dp, top = if (featured) 38.dp else 8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFBFF3D3))
                        .border(1.dp, Color(0xB3FFFFFF), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            if (onToggleCart != null && l.status != "sold") {
                Text(
                    if (inCart) "\u2713" else "+",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (inCart) Color.White else OnBrand,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .size(34.dp)
                        .clip(CircleShape)
                        .then(if (inCart) Modifier.background(Purple) else Modifier.background(BrandBright))
                        .pressScale({ onToggleCart() }, 0.9f)
                        .wrapContentSize(Alignment.Center)
                )
            }
            if (l.status == "sold") {
                Box(
                    Modifier.matchParentSize().clip(RoundedCornerShape(14.dp)).background(Color(0x8C140A14)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("SOLD", color = Color.White, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
                }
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
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 3.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("\uD83D\uDCCD", fontSize = 11.sp)
            Spacer(Modifier.width(4.dp))
            Text(
                l.sellerCampus.ifBlank { l.location },
                fontSize = 12.sp,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CategoryTile(emoji: String, label: String, selected: Boolean, tint: Color, onClick: () -> Unit) {
    Column(
        Modifier.width(74.dp).pressScale(onClick, 0.92f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(tint.copy(alpha = 0.22f))
                .border(2.dp, if (selected) Purple else Color.Transparent, RoundedCornerShape(18.dp))
        )
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Purple else TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
