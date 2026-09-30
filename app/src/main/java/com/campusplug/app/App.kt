package com.campusplug.app

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

@Composable
fun CampusPlugApp(auth: FirebaseAuth, user: FirebaseUser) {
    val db = remember { FirebaseFirestore.getInstance() }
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
        loading -> LoadingScreen()
        c == null -> CampusScreen(onPick = { picked ->
            db.collection("users").document(user.uid)
                .set(mapOf("university" to picked, "universityId" to picked), SetOptions.merge())
            campus = picked
        })
        else -> Shell(auth, user, c)
    }
}

private sealed interface Route {
    object Tabs : Route
    object Sell : Route
    class Detail(val listing: Listing) : Route
    class Chat(val convo: Conversation) : Route
}

private enum class HomeTab { Market, Messages, Account }

@Composable
private fun Shell(auth: FirebaseAuth, user: FirebaseUser, campus: String) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = LocalContext.current
    var route by remember { mutableStateOf<Route>(Route.Tabs) }
    var tab by remember { mutableStateOf(HomeTab.Market) }
    val blocked = rememberBlocked(user.uid)
    val blockedIds = blocked.map { it.id }.toSet()
    val isAdmin = user.email.equals(CONTACT_EMAIL, ignoreCase = true)

    BackHandler(enabled = route !is Route.Tabs) { route = Route.Tabs }
    BackHandler(enabled = route is Route.Tabs && tab != HomeTab.Market) { tab = HomeTab.Market }

    fun messageSeller(l: Listing) {
        startConversation(
            db, user, l,
            onReady = { route = Route.Chat(it) },
            onError = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        )
    }

    Surface(modifier = Modifier.fillMaxSize().statusBarsPadding(), color = Background) {
        when (val r = route) {
            is Route.Sell -> SellScreen(campus, user, onDone = { route = Route.Tabs })

            is Route.Detail -> DetailScreen(
                l = r.listing,
                mine = r.listing.sellerId == user.uid,
                isAdmin = isAdmin,
                onFeature = { days ->
                    val until = com.google.firebase.Timestamp(
                        java.util.Date(System.currentTimeMillis() + days * 86_400_000L)
                    )
                    db.collection("listings").document(r.listing.id)
                        .update(mapOf("featured" to true, "featuredUntil" to until))
                        .addOnSuccessListener {
                            Toast.makeText(context, "Featured for $days days", Toast.LENGTH_SHORT).show()
                        }
                        .addOnFailureListener {
                            Toast.makeText(context, it.message ?: "Couldn't feature it.", Toast.LENGTH_LONG).show()
                        }
                    route = Route.Tabs
                },
                onUnfeature = {
                    db.collection("listings").document(r.listing.id)
                        .update(mapOf("featured" to false, "featuredUntil" to 0))
                        .addOnSuccessListener {
                            Toast.makeText(context, "Removed from featured", Toast.LENGTH_SHORT).show()
                        }
                        .addOnFailureListener {
                            Toast.makeText(context, it.message ?: "Couldn't update it.", Toast.LENGTH_LONG).show()
                        }
                    route = Route.Tabs
                },
                onBack = { route = Route.Tabs },
                onMessage = { messageSeller(r.listing) },
                onSold = {
                    db.collection("listings").document(r.listing.id).update("status", "sold")
                    Toast.makeText(context, "Marked as sold", Toast.LENGTH_SHORT).show()
                    route = Route.Tabs
                },
                onDelete = {
                    db.collection("listings").document(r.listing.id).delete()
                    Toast.makeText(context, "Listing deleted", Toast.LENGTH_SHORT).show()
                    route = Route.Tabs
                },
                onReport = { reason ->
                    submitReport(db, user.uid, r.listing, reason) { ok ->
                        Toast.makeText(
                            context,
                            if (ok) "Report sent. Thanks for helping keep campus safe." else "Couldn't send the report. Try again.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            )

            is Route.Chat -> ChatScreen(
                convo = r.convo,
                me = user,
                onBack = { route = Route.Tabs },
                onBlock = {
                    blockUser(db, user.uid, r.convo.otherId(user.uid), r.convo.otherName(user.uid))
                    Toast.makeText(context, "Blocked ${r.convo.otherName(user.uid)}", Toast.LENGTH_SHORT).show()
                    route = Route.Tabs
                }
            )

            is Route.Tabs -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        HomeTab.Market -> MarketScreen(
                            campus = campus,
                            me = user,
                            onSell = { route = Route.Sell },
                            onOpen = { route = Route.Detail(it) },
                            onProfile = { tab = HomeTab.Account },
                            blockedIds = blockedIds
                        )
                        HomeTab.Messages -> InboxScreen(user, blockedIds, onOpen = { route = Route.Chat(it) })
                        HomeTab.Account -> AccountScreen(auth, user, campus, blocked)
                    }
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Surface1)
                        .navigationBarsPadding()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NavItem(Icons.Default.Home, "Market", tab == HomeTab.Market) { tab = HomeTab.Market }

                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Purple)
                                .clickable { route = Route.Sell },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Post a listing", tint = Color.White)
                        }
                    }

                    NavItem(Icons.Default.Email, "Messages", tab == HomeTab.Messages) { tab = HomeTab.Messages }
                    NavItem(Icons.Default.Person, "Account", tab == HomeTab.Account) { tab = HomeTab.Account }
                }
            }
        }
    }
}

@Composable
private fun RowScope.NavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val tint = if (selected) PurpleLight else TextSecondary
    Column(
        Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = 11.sp,
            color = tint,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
