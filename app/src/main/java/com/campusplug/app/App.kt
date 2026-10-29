package com.campusplug.app

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

private fun saveCampus(db: FirebaseFirestore, uid: String, picked: String) {
    db.collection("users").document(uid)
        .set(mapOf("university" to picked, "universityId" to picked), SetOptions.merge())
}

@Composable
fun CampusPlugApp(auth: FirebaseAuth, user: FirebaseUser) {
    val db = remember { FirebaseFirestore.getInstance() }
    val banned = rememberBanned(user.uid)
    var campus by remember(user.uid) { mutableStateOf<String?>(null) }
    var loading by remember(user.uid) { mutableStateOf(true) }
    var failed by remember(user.uid) { mutableStateOf(false) }
    var slow by remember(user.uid) { mutableStateOf(false) }
    var attempt by remember(user.uid) { mutableStateOf(0) }

    LaunchedEffect(user.uid, attempt) {
        loading = true
        failed = false
        slow = false
        db.collection("users").document(user.uid).get()
            .addOnSuccessListener { doc ->
                campus = doc.getString("university")?.takeIf { it.isNotBlank() }
                loading = false
            }
            .addOnFailureListener {
                failed = true
                loading = false
            }
        delay(9000)
        if (loading) slow = true
    }

    val c = campus
    when {
        banned && !isAdminUser(user) -> BannedScreen { auth.signOut() }
        loading -> if (slow) SlowStartScreen(false) { attempt += 1 } else LoadingScreen()
        failed && c == null -> SlowStartScreen(true) { attempt += 1 }
        c == null -> CampusScreen(onPick = { picked ->
            saveCampus(db, user.uid, picked)
            campus = picked
        })
        else -> Shell(auth, user, c) { picked ->
            saveCampus(db, user.uid, picked)
            campus = picked
        }
    }
}

private sealed interface Sheet {
    class Detail(val listing: Listing) : Sheet
    object Sell : Sheet
    class Report(val listing: Listing) : Sheet
    object MyListings : Sheet
    object EditName : Sheet
    object Blocked : Sheet
    object About : Sheet
    object DeleteAccount : Sheet
    object GetVerified : Sheet
    object Wanted : Sheet
    object Dashboard : Sheet
    object Cart : Sheet
    class Profile(val sellerId: String, val sellerName: String, val campus: String, val from: Listing?) : Sheet
}

private enum class HomeTab { Home, Saved, Chats, Account }

@Composable
private fun Shell(auth: FirebaseAuth, user: FirebaseUser, campus: String, onCampusChange: (String) -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = LocalContext.current
    var tab by remember { mutableStateOf(HomeTab.Home) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var chat by remember { mutableStateOf<Conversation?>(null) }
    var lastChat by remember { mutableStateOf<Conversation?>(null) }
    var showAdmin by remember { mutableStateOf(false) }
    var pickCampus by remember { mutableStateOf(false) }
    val blocked = rememberBlocked(user.uid)
    val blockedIds = blocked.map { it.id }.toSet()
    val favoriteIds = rememberFavorites(user.uid)
    val cart = rememberCart(user.uid)
    var chatDraft by remember { mutableStateOf("") }
    val verifiedIds = rememberVerifiedIds()
    val appConfig = rememberAppConfig()
    val versionContext = LocalContext.current
    val versionCode = remember { appVersionCode(versionContext) }
    val isAdmin = isAdminUser(user)

    val convoState = rememberConversations(user.uid)
    val unreadTotal = convoState.items.count { it.isUnread(user.uid) && it.otherId(user.uid) !in blockedIds }
    var notifyOn by remember { mutableStateOf(Prefs.notifyEnabled(context)) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) toast("Notifications are blocked in Android settings")
    }
    fun toggleNotifications() {
        val on = !Prefs.notifyEnabled(context)
        Prefs.setNotify(context, on)
        notifyOn = on
        if (on && Build.VERSION.SDK_INT >= 33 && !canNotify(context)) {
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !canNotify(context) && !Prefs.askedPermission(context)) {
            Prefs.setAskedPermission(context)
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        registerPushToken(user.uid)
        touchActive(context, user)
        Track.identify(user.uid, campus)
    }
    PresenceHeartbeat(user, campus)
    val baseline = remember { mutableMapOf<String, Long>() }
    var primed by remember { mutableStateOf(false) }
    LaunchedEffect(convoState.items, convoState.synced) {
        if (!convoState.synced) return@LaunchedEffect
        for (c in convoState.items) {
            val prev = baseline[c.id]
            baseline[c.id] = c.lastMessageAt
            val fresh = primed && (prev == null || c.lastMessageAt > prev)
            val incoming = c.lastSenderId.isNotBlank() && c.lastSenderId != user.uid &&
                c.otherId(user.uid) !in blockedIds
            if (fresh && incoming && c.id != AppState.openChatId) {
                val who = c.otherName(user.uid)
                if (AppState.foreground) toast(who + ": " + previewText(c.lastMessage).take(40))
                else showMessageNotification(context, c.id, who, previewText(c.lastMessage), c.listingTitle)
            }
        }
        primed = true
    }
    LaunchedEffect(chat) { AppState.openChatId = chat?.id }
    LaunchedEffect(Nav.pendingChat, convoState.items) {
        val id = Nav.pendingChat
        if (id != null) {
            val c = convoState.items.find { it.id == id }
            if (c != null) {
                chat = c
                Nav.pendingChat = null
            }
        }
    }

    LaunchedEffect(Unit) { Recent.load(context) }

    // Tell the student when something they saved got cheaper since they last looked.
    LaunchedEffect(favoriteIds) {
        if (favoriteIds.isEmpty()) return@LaunchedEffect
        val drops = checkSavedPriceDrops(context, com.google.firebase.firestore.FirebaseFirestore.getInstance(), favoriteIds)
        drops.take(2).forEach { toast("\u2193 " + it.title + " dropped to " + formatPrice(it.price)) }
    }

    LaunchedEffect(Nav.pendingListing) {
        val id = Nav.pendingListing
        if (id != null) {
            Nav.pendingListing = null
            com.google.firebase.firestore.FirebaseFirestore.getInstance()
                .collection("listings").document(id).get()
                .addOnSuccessListener { s ->
                    if (s.exists()) {
                        Track.event("listing_link_opened")
                        sheet = Sheet.Detail(s.toListing())
                    } else {
                        toast("That listing is no longer available")
                    }
                }
                .addOnFailureListener { toast("Couldn't open that listing") }
        }
    }

    LaunchedEffect(chat) { if (chat != null) lastChat = chat }

    BackHandler(enabled = tab != HomeTab.Home) { tab = HomeTab.Home }
    BackHandler(enabled = showAdmin) { showAdmin = false }
    BackHandler(enabled = pickCampus) { pickCampus = false }
    BackHandler(enabled = chat != null) { chat = null }
    BackHandler(enabled = sheet != null) { sheet = null }

    fun toggleFavorite(l: Listing) {
        if (l.id !in favoriteIds) ListingStats.save(db, l.id)
        setFavorite(db, user.uid, l.id, l.id !in favoriteIds)
    }

    fun toggleCart(l: Listing) {
        if (l.id in cart) {
            setCartQty(db, user.uid, l.id, 0)
            toast("Removed from cart")
        } else {
            setCartQty(db, user.uid, l.id, 1)
            toast("Added to cart")
        }
    }

    LaunchedEffect(chat) { if (chat == null) chatDraft = "" }

    fun messageSeller(l: Listing) {
        startConversation(
            db, user, l,
            onReady = { sheet = null; chat = it },
            onError = { toast(it) }
        )
    }

    CompositionLocalProvider(LocalVerified provides verifiedIds) {
    Box(Modifier.fillMaxSize().glassBackdrop()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            AnnouncementBar(appConfig)
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 24 }) togetherWith fadeOut(tween(140))
                },
                label = "tab"
            ) { t ->
                when (t) {
                    HomeTab.Home -> MarketScreen(
                        campus = campus,
                        me = user,
                        onSell = { sheet = Sheet.Sell },
                        onOpen = { sheet = Sheet.Detail(it) },
                        onTheme = { toggleDark(context) },
                        onCampus = { pickCampus = true },
                        onBell = { tab = HomeTab.Chats },
                        unreadCount = unreadTotal,
                        blockedIds = blockedIds,
                        favoriteIds = favoriteIds,
                        onToggleFavorite = { toggleFavorite(it) },
                        onWanted = { sheet = Sheet.Wanted },
                        cartIds = cart.keys,
                        cartCount = cart.values.sum(),
                        onToggleCart = { toggleCart(it) },
                        onCart = { sheet = Sheet.Cart }
                    )
                    HomeTab.Saved -> SavedScreen(
                        me = user,
                        favoriteIds = favoriteIds,
                        blockedIds = blockedIds,
                        onOpen = { sheet = Sheet.Detail(it) },
                        onToggleFavorite = { toggleFavorite(it) }
                    )
                    HomeTab.Chats -> InboxScreen(user, convoState.items, convoState.error, blockedIds, onOpen = { chat = it })
                    HomeTab.Account -> AccountScreen(
                        auth = auth,
                        user = user,
                        campus = campus,
                        isAdmin = isAdmin,
                        onYourListings = { sheet = Sheet.MyListings },
                        onEditName = { sheet = Sheet.EditName },
                        onCampus = { pickCampus = true },
                        onBlocked = { sheet = Sheet.Blocked },
                        onAdmin = { showAdmin = true },
                        onAbout = { sheet = Sheet.About },
                        onDelete = { sheet = Sheet.DeleteAccount },
                        notifyOn = notifyOn,
                        onNotifications = { toggleNotifications() },
                        verified = user.uid in verifiedIds,
                        onVerify = { sheet = Sheet.GetVerified },
                        savedCount = favoriteIds.size,
                        chatsCount = convoState.items.size,
                        onDashboard = { sheet = Sheet.Dashboard },
                        onWanted = { sheet = Sheet.Wanted }
                    )
                }
            }
        }

        if (cart.isNotEmpty() && (tab == HomeTab.Home || tab == HomeTab.Saved) && sheet == null && chat == null && !showAdmin && !pickCampus) {
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 98.dp)) {
                Text(
                    "\uD83D\uDED2 Cart \u2022 " + cart.values.sum(),
                    color = OnBrand,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .pressScale({ sheet = Sheet.Cart }, 0.95f)
                        .clip(CircleShape)
                        .background(BrandBright)
                        .padding(horizontal = 18.dp, vertical = 11.dp)
                )
            }
        }

        FloatingNav(
            tab = tab,
            onTab = { tab = it },
            onPost = { sheet = Sheet.Sell },
            chatBadge = unreadTotal,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        AnimatedVisibility(
            visible = showAdmin,
            enter = slideInVertically(tween(300)) { it } + fadeIn(),
            exit = slideOutVertically(tween(250)) { it } + fadeOut()
        ) {
            Box(Modifier.fillMaxSize().glassBackdrop().statusBarsPadding().navigationBarsPadding()) {
                AdminScreen(user, campus) { showAdmin = false }
            }
        }

        AnimatedVisibility(
            visible = pickCampus,
            enter = slideInVertically(tween(300)) { it } + fadeIn(),
            exit = slideOutVertically(tween(250)) { it } + fadeOut()
        ) {
            CampusScreen(onPick = { picked ->
                onCampusChange(picked)
                pickCampus = false
            })
        }

        AnimatedVisibility(
            visible = chat != null,
            enter = slideInHorizontally(tween(300)) { it } + fadeIn(),
            exit = slideOutHorizontally(tween(250)) { it } + fadeOut()
        ) {
            val c = chat ?: lastChat
            if (c != null) {
                Box(Modifier.fillMaxSize().glassBackdrop()) {
                    ChatScreen(
                        convo = c,
                        me = user,
                        onBack = { chat = null },
                        draft = chatDraft,
                        onOpenListing = { sheet = Sheet.Detail(it) },
                        onRateSeller = { sheet = Sheet.Profile(c.otherId(user.uid), c.otherName(user.uid), "", null) },
                        onBlock = {
                            blockUser(db, user.uid, c.otherId(user.uid), c.otherName(user.uid))
                            toast("Blocked ${c.otherName(user.uid)}")
                            chat = null
                        }
                    )
                }
            }
        }

        val s = sheet
        if (s != null) {
            SheetHost(onClose = { sheet = null }) {
                when (s) {
                    is Sheet.Detail -> {
                    // Remember what this student looked at, for the Recently viewed shelf.
                    LaunchedEffect(s.listing.id) {
                        if (s.listing.sellerId != user.uid) Recent.add(context, s.listing.id)
                        ListingStats.view(db, s.listing, user.uid)
                    }
                    DetailContent(
                        l = s.listing,
                        mine = s.listing.sellerId == user.uid,
                        isAdmin = isAdmin,
                        onProfile = { sheet = Sheet.Profile(s.listing.sellerId, s.listing.sellerName, s.listing.sellerCampus, s.listing) },
                        onMessage = { messageSeller(s.listing) },
                        favorite = s.listing.id in favoriteIds,
                        onToggleFavorite = { toggleFavorite(s.listing) },
                        inCart = s.listing.id in cart,
                        onToggleCart = { toggleCart(s.listing) },
                        onTogglePause = {
                            val nowPaused = !s.listing.paused
                            db.collection("listings").document(s.listing.id).update("paused", nowPaused)
                            toast(if (nowPaused) "Paused. It's hidden from Home until you resume." else "Resumed. It's back on Home.")
                            sheet = null
                        },
                        onSold = {
                            // If only one student chatted about it, remember them as the buyer.
                            val buyers = convoState.items
                                .filter { it.listingId == s.listing.id && it.buyerId != user.uid }
                                .map { it.buyerId }.distinct()
                            if (s.listing.isService) {
                                toast("Services stay listed. Use Pause if you are fully booked.")
                            } else {
                                markListingSold(db, s.listing.id, if (buyers.size == 1) buyers[0] else "") { ok ->
                                    toast(if (ok) "Marked as " + closedWord(s.listing.category).lowercase() else "Couldn't update it. Try again.")
                                }
                            }
                            sheet = null
                        },
                        onChangePrice = { np ->
                            changeListingPrice(db, s.listing, np) { ok, dropped ->
                                toast(
                                    if (!ok) "Couldn't change the price. Try again."
                                    else if (dropped) "Price lowered. Students who saved it will see the drop."
                                    else "Price updated"
                                )
                            }
                            sheet = null
                        },
                        onDelete = {
                            db.collection("listings").document(s.listing.id).delete()
                            toast("Listing deleted")
                            sheet = null
                        },
                        onReport = { sheet = Sheet.Report(s.listing) },
                        onBlock = {
                            blockUser(db, user.uid, s.listing.sellerId, s.listing.sellerName)
                            toast("${s.listing.sellerName} blocked")
                            sheet = null
                        },
                        onFeature = { days ->
                            val now = System.currentTimeMillis()
                            val until = com.google.firebase.Timestamp(java.util.Date(now + days * 86_400_000L))
                            val ref = db.collection("listings").document(s.listing.id)
                            ref.update(mapOf("featured" to true, "featuredUntil" to until, "featuredAt" to com.google.firebase.Timestamp(java.util.Date(now))))
                                .addOnSuccessListener { toast("Featured for $days days. It is now first on Home.") }
                                .addOnFailureListener {
                                    ref.update(mapOf("featured" to true, "featuredUntil" to until))
                                        .addOnSuccessListener { toast("Featured for $days days") }
                                        .addOnFailureListener { e -> toast(e.message ?: "Couldn't feature it.") }
                                }
                            sheet = null
                        },
                        onUnfeature = {
                            db.collection("listings").document(s.listing.id)
                                .update(mapOf("featured" to false, "featuredUntil" to 0))
                                .addOnSuccessListener { toast("Removed from featured") }
                                .addOnFailureListener { toast(it.message ?: "Couldn't update it.") }
                            sheet = null
                        }
                    )
                    }
                    is Sheet.Cart -> CartContent(
                        cart = cart,
                        blockedIds = blockedIds,
                        onOpen = { sheet = Sheet.Detail(it) },
                        onChangeQty = { id, q -> setCartQty(db, user.uid, id, q) },
                        onClear = { clearCart(db, user.uid) },
                        onBrowse = { sheet = null; tab = HomeTab.Home },
                        onMessageSeller = { l, text ->
                            chatDraft = text
                            startConversation(
                                db, user, l,
                                onReady = { sheet = null; chat = it },
                                onError = { toast(it) }
                            )
                        }
                    )
                    is Sheet.Sell -> SellContent(campus, user) { sheet = null }
                    is Sheet.Report -> ReportContent(s.listing, user) { sheet = null }
                    is Sheet.MyListings -> YourListingsContent(user)
                    is Sheet.Wanted -> WantedContent(user, campus, blockedIds) { w ->
                        startWantedChat(
                            db, user, w,
                            onReady = { sheet = null; chat = it },
                            onError = { toast(it) }
                        )
                    }
                    is Sheet.Dashboard -> DashboardContent(
                        user = user,
                        chatCounts = convoState.items.groupingBy { it.listingId }.eachCount(),
                        onOpen = { sheet = Sheet.Detail(it) }
                    )
                    is Sheet.EditName -> EditProfileContent(user) { sheet = null }
                    is Sheet.Blocked -> BlockedContent(user, blocked)
                    is Sheet.About -> AboutContent()
                    is Sheet.DeleteAccount -> DeleteAccountContent(auth, user) { sheet = null }
                    is Sheet.GetVerified -> GetVerifiedContent(user, campus, user.uid in verifiedIds) { sheet = null }
                    is Sheet.Profile -> SellerProfileContent(
                        sellerId = s.sellerId,
                        sellerName = s.sellerName,
                        campus = s.campus,
                        me = user,
                        isAdmin = isAdmin,
                        chatWithSeller = convoState.items.firstOrNull { it.otherId(user.uid) == s.sellerId }?.id,
                        onBack = { sheet = s.from?.let { Sheet.Detail(it) } },
                        onOpenListing = { sheet = Sheet.Detail(it) }
                    )
                }
            }
        }

        if (!isAdmin && appConfig.minVersion > versionCode) UpdateRequiredScreen(appConfig)
        ToastHost(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 14.dp))
    }
    }
}

/** Liquid-glass pill with four tabs and a raised bright-orange Post button in the middle. */
@Composable
private fun FloatingNav(
    tab: HomeTab,
    onTab: (HomeTab) -> Unit,
    onPost: () -> Unit,
    chatBadge: Int = 0,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    fun go(t: HomeTab) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onTab(t)
    }
    Box(
        modifier
            .navigationBarsPadding()
            .padding(bottom = 16.dp)
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(70.dp)
                .card(RoundedCornerShape(30.dp))
                .background(Surface1.copy(alpha = 0.92f), RoundedCornerShape(30.dp))
                .border(1.dp, Brush.verticalGradient(listOf(GlassEdgeTop, GlassEdgeBottom)), RoundedCornerShape(30.dp))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavSlot(NavIcon.Home, "Home", tab == HomeTab.Home) { go(HomeTab.Home) }
            NavSlot(NavIcon.Heart, "Saved", tab == HomeTab.Saved) { go(HomeTab.Saved) }
            Box(Modifier.weight(1f).height(56.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .offset(y = (-10).dp)
                        .size(56.dp)
                        .pressScale({
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onPost()
                        }, 0.92f)
                        .shadow(14.dp, RoundedCornerShape(20.dp), ambientColor = Color(0xFFFF6A13).copy(alpha = 0.5f), spotColor = Color(0xFFFF6A13).copy(alpha = 0.5f))
                        .clip(RoundedCornerShape(20.dp))
                        .background(BrandBright)
                        .border(1.dp, Brush.verticalGradient(listOf(Color(0xB3FFFFFF), Color(0x1AFFFFFF))), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("＋", color = OnBrand, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                }
            }
            NavSlot(NavIcon.Chat, "Chats", tab == HomeTab.Chats, chatBadge) { go(HomeTab.Chats) }
            NavSlot(NavIcon.Person, "Profile", tab == HomeTab.Account) { go(HomeTab.Account) }
        }
    }
}

@Composable
private fun RowScope.NavSlot(icon: NavIcon, label: String, selected: Boolean, badge: Int = 0, onClick: () -> Unit) {
    val pill by animateColorAsState(if (selected) Color(0xFFFF6A13).copy(alpha = 0.22f) else Color.Transparent, label = "navPill")
    Column(
        Modifier
            .weight(1f)
            .height(54.dp)
            .pressScale(onClick, 0.92f)
            .clip(RoundedCornerShape(22.dp))
            .background(pill),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box {
            NavGlyph(icon, if (selected) TextPrimary else TextSecondary, selected, 24.dp)
            if (badge > 0) {
                Text(
                    if (badge > 9) "9+" else badge.toString(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 10.dp, y = (-6).dp)
                        .clip(CircleShape)
                        .background(HeartRed)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) TextPrimary else TextSecondary
        )
    }
}
