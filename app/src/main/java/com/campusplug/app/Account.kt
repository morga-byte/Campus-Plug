package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun AccountScreen(
    auth: FirebaseAuth,
    user: FirebaseUser,
    campus: String,
    isAdmin: Boolean,
    onYourListings: () -> Unit,
    onEditName: () -> Unit,
    onCampus: () -> Unit,
    onBlocked: () -> Unit,
    onAdmin: () -> Unit,
    onAbout: () -> Unit,
    onDelete: () -> Unit,
    notifyOn: Boolean = true,
    onNotifications: () -> Unit = {},
    verified: Boolean = false,
    onVerify: () -> Unit = {},
    savedCount: Int = 0,
    chatsCount: Int = 0,
    onDashboard: () -> Unit = {},
    onWanted: () -> Unit = {}
) {
    val context = LocalContext.current
    val name = user.displayName?.takeIf { it.isNotBlank() } ?: "Student"

    var listingsCount by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(user.uid) {
        FirebaseFirestore.getInstance().collection("listings")
            .whereEqualTo("sellerId", user.uid)
            .count()
            .get(AggregateSource.SERVER)
            .addOnSuccessListener { listingsCount = it.count.toInt() }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFFFE3C9), Color(0xFFFFB877))))
                    .pressScale(onEditName, 0.98f)
                    .padding(18.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(name, 64.dp)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(name, modifier = Modifier.weight(1f, fill = false), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Color(0xFF1D1521), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (verified) VerifiedMark(markSize = 18.dp)
                    }
                    Text("\uD83D\uDCCD " + campus, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF5C3A1E), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("\u203A", fontSize = 28.sp, color = Color(0xFF1D1521))
            }
        }

        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                StatCell(listingsCount?.toString() ?: "-", "Listings")
                StatCell(savedCount.toString(), "Saved")
                StatCell(chatsCount.toString(), "Chats")
            }
        }

        item {
            Column(Modifier.fillMaxWidth().card(RoundedCornerShape(24.dp))) {
                AccountRow("\uD83D\uDCE6", "Your listings", "", onYourListings)
                RowDivider()
                AccountRow("\uD83D\uDCCA", "Seller dashboard", "", onDashboard)
                RowDivider()
                AccountRow("\uD83D\uDD0E", "Wanted board", "", onWanted)
                RowDivider()
                AccountRow(if (verified) "\u2705" else "\uD83C\uDF93", "Verified student", if (verified) "Verified" else "Get badge", onVerify)
                RowDivider()
                AccountRow("\u270F\uFE0F", "Your name", name, onEditName)
                RowDivider()
                AccountRow("\uD83C\uDF19", "Dark mode", if (CpDark.enabled) "On" else "Off") { toggleDark(context) }
                RowDivider()
                AccountRow("\uD83D\uDD14", "Notifications", if (notifyOn) "On" else "Off", onNotifications)
                RowDivider()
                AccountRow("\uD83D\uDCCD", "Change campus", "", onCampus)
                RowDivider()
                AccountRow("\uD83D\uDEAB", "Blocked people", "", onBlocked)
                if (isAdmin) {
                    RowDivider()
                    AccountRow("\uD83D\uDEE1\uFE0F", "Admin panel", "", onAdmin)
                }
                RowDivider()
                AccountRow("\uD83D\uDD12", "About and privacy", "", onAbout)
                RowDivider()
                AccountRow("\uD83D\uDEAA", "Log out", "") { auth.signOut() }
            }
        }

        item {
            GhostButton("Delete account", onDelete, Modifier.fillMaxWidth(), Danger)
            Spacer(Modifier.height(12.dp))
            Text("Campus Plug, $BUILD_LABEL", fontSize = 12.sp, color = TextSecondary)
        }
    }
}

@Composable
private fun RowScope.StatCell(value: String, label: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        Text(label, fontSize = 13.sp, color = TextSecondary)
    }
}

@Composable
private fun RowDivider() {
    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(1.dp).background(Border))
}

@Composable
private fun AccountRow(emoji: String, label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressScale(onClick, 0.99f).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(Purple.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) { Text(emoji, fontSize = 18.sp) }
        Text(label, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = TextPrimary)
        if (value.isNotBlank()) {
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
        }
        Text("\u203A", color = TextSecondary, fontSize = 20.sp)
    }
}
