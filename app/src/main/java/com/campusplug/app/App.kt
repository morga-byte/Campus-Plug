package com.campusplug.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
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
    class Chat(val convo: Conversation) : Route
}

private enum class HomeTab(val label: String) {
    Market("Market"), Messages("Messages"), Account("Account")
}

@Composable
private fun Shell(auth: FirebaseAuth, user: FirebaseUser, campus: String) {
    val db = remember { FirebaseFirestore.getInstance() }
    var route by remember { mutableStateOf<Route>(Route.Tabs) }
    var tab by remember { mutableStateOf(HomeTab.Market) }
    var notice by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = route !is Route.Tabs) { route = Route.Tabs }

    Surface(modifier = Modifier.fillMaxSize().statusBarsPadding(), color = Background) {
        when (val r = route) {
            is Route.Sell -> SellScreen(campus, user, onDone = { route = Route.Tabs })
            is Route.Chat -> ChatScreen(r.convo, user, onBack = { route = Route.Tabs })
            is Route.Tabs -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (tab) {
                        HomeTab.Market -> MarketScreen(
                            campus = campus,
                            me = user,
                            onSell = { route = Route.Sell },
                            onMessage = { listing ->
                                startConversation(
                                    db, user, listing,
                                    onReady = { route = Route.Chat(it) },
                                    onError = { notice = it }
                                )
                            }
                        )
                        HomeTab.Messages -> InboxScreen(user, onOpen = { route = Route.Chat(it) })
                        HomeTab.Account -> AccountScreen(auth, user, campus)
                    }
                }
                if (notice != null) {
                    Text(notice!!, color = Color(0xFFFF7777), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp))
                }
                Row(Modifier.fillMaxWidth().background(CardBackground).navigationBarsPadding()) {
                    HomeTab.values().forEach { t ->
                        Box(
                            Modifier
                                .weight(1f)
                                .clickable { tab = t }
                                .padding(vertical = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                t.label,
                                color = if (t == tab) PurpleLight else TextSecondary,
                                fontWeight = if (t == tab) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountScreen(auth: FirebaseAuth, user: FirebaseUser, campus: String) {
    var name by remember { mutableStateOf(user.displayName ?: "") }
    var saved by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Spacer(Modifier.height(14.dp))
        Text("Account", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(10.dp))
        Text(user.email ?: "", color = TextSecondary)
        Text(campus, color = TextSecondary)
        Spacer(Modifier.height(20.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { name = it; saved = false },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Your name (shown to buyers and sellers)") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors()
        )
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                val req = UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()
                user.updateProfile(req).addOnSuccessListener { saved = true }
            },
            enabled = name.isNotBlank(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Purple)
        ) { Text(if (saved) "Saved ✓" else "Save name") }

        Spacer(Modifier.height(30.dp))
        TextButton(onClick = { auth.signOut() }) { Text("Log out", color = Color(0xFFFF7777)) }
    }
}
