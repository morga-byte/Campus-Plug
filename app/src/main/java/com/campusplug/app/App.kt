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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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

    LaunchedEffect(user.uid) {
        db.collection("users").document(user.uid).get()
            .addOnSuccessListener { doc ->
                campus = doc.getString("university")?.takeIf { it.isNotBlank() }
                loading = false
            }
            .addOnFailureListener { loading = false }
    }

    val c = campus
    when {
        banned && !isAdminUser(user) -> BannedScreen { auth.signOut() }
        loading -> LoadingScreen()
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
                if (AppState.foreground) toast(who + ": " + c.lastMessage.take(40))
                else showMessageNotification(context, c.id, who, c.lastMessage, c.listingTitle)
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

    LaunchedEffect(chat) { if (chat != null) lastChat = chat }

    BackHandler(enabled = tab != HomeTab.Home) { tab = HomeTab.Home }
    BackHandler(enabled = showAdmin) { showAdmin = false }
    BackHandler(enabled = pickCampus) { pickCampus = false }
    BackHandler(enabled = chat != null) { chat = null }
    BackHandler(enabled = sheet != null) { sheet = null }

    fun toggleFavorite(l: Listing) {
        setFavorite(db, user.uid, l.id, l.id !in favoriteIds)
    }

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
                        onToggleFavorite = { toggleFavorite(it) }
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
                        onVerify = { sheet = Sheet.GetVerified }
                    )
                }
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
                    is Sheet.Detail -> DetailContent(
                        l = s.listing,
                        mine = s.listing.sellerId == user.uid,
                        isAdmin = isAdmin,
                        onProfile = { sheet = Sheet.Profile(s.listing.sellerId, s.listing.sellerName, s.listing.sellerCampus, s.listing) },
                        onMessage = { messageSeller(s.listing) },
                        onSold = {
                            db.collection("listings").document(s.listing.id).update("status", "sold", "quantity", 0)
                            toast("Marked as sold")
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
                            val until = com.google.firebase.Timestamp(
                                java.util.Date(System.currentTimeMillis() + days * 86_400_000L)
                            )
                            db.collection("listings").document(s.listing.id)
                                .update(mapOf("featured" to true, "featuredUntil" to until))
                                .addOnSuccessListener { toast("Featured for $days days") }
                                .addOnFailureListener { toast(it.message ?: "Couldn't feature it.") }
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
                    is Sheet.Sell -> SellContent(campus, user) { sheet = null }
                    is Sheet.Report -> ReportContent(s.listing, user) { sheet = null }
                    is Sheet.MyListings -> YourListingsContent(user)
                    is Sheet.EditName -> EditNameContent(user) { sheet = null }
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

/** Floating card with four tabs and a raised orange Post button in the middle. */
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
            .padding(bottom = 14.dp)
            .widthIn(max = 500.dp)
            .fillMaxWidth(0.94f)
    ) {
        Row(
            Modifier
                .padding(top = 34.dp)
                .fillMaxWidth()
                .card(RoundedCornerShape(30.dp))
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            NavSlot("🏠", "Home", tab == HomeTab.Home) { go(HomeTab.Home) }
            NavSlot("🤍", "Saved", tab == HomeTab.Saved) { go(HomeTab.Saved) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(30.dp))
                Text("Post", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            }
            NavSlot("💬", "Chats", tab == HomeTab.Chats, chatBadge) { go(HomeTab.Chats) }
            NavSlot("👤", "Account", tab == HomeTab.Account) { go(HomeTab.Account) }
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .size(60.dp)
                .pressScale({
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPost()
                }, 0.92f)
                .shadow(14.dp, CircleShape, ambientColor = Purple.copy(alpha = 0.45f), spotColor = Purple.copy(alpha = 0.55f))
                .clip(CircleShape)
                .background(BrandBrush)
                .border(5.dp, Background, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("＋", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RowScope.NavSlot(emoji: String, label: String, selected: Boolean, badge: Int = 0, onClick: () -> Unit) {
    val lift by animateDpAsState(if (selected) (-2).dp else 0.dp, label = "lift")
    val scale by animateFloatAsState(
        if (selected) 1.12f else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "navScale"
    )
    Column(
        Modifier.weight(1f).pressScale(onClick, 0.9f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.offset(y = lift).graphicsLayer { scaleX = scale; scaleY = scale }) {
            Text(emoji, fontSize = 22.sp)
            if (badge > 0) {
                Text(
                    if (badge > 9) "9+" else badge.toString(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 10.dp, y = (-4).dp)
                        .clip(CircleShape)
                        .background(HeartRed)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Purple else TextSecondary
        )
    }
}
