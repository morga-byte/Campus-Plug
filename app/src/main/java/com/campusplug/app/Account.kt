package com.campusplug.app

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
    var askLogout by remember { mutableStateOf(false) }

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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item { Entrance(0) { AcHeader(name, campus, verified, onEditName) } }

        item {
            Entrance(1) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AcStat(listingsCount, "Listings", onYourListings)
                    AcStat(savedCount, "Saved", null)
                    AcStat(chatsCount, "Chats", null)
                }
            }
        }

        item {
            Entrance(2) {
                AcSection("Selling") {
                    AcRow("\uD83D\uDCE6", "Your listings", "Edit, pause or remove", onYourListings)
                    AcDivider()
                    AcRow("\uD83D\uDCCA", "Inventory", "Stock, sales and revenue", onDashboard)
                    AcDivider()
                    AcRow("\uD83D\uDD0E", "Wanted board", "Ask for what you need", onWanted)
                }
            }
        }

        item {
            Entrance(3) {
                AcSection("Your account") {
                    AcRow("\u270F\uFE0F", "Your profile", "Name, bio and contact details", onEditName)
                    AcDivider()
                    AcRow(
                        if (verified) "\u2705" else "\uD83C\uDF93",
                        "Verified student",
                        if (verified) "You have the badge" else "Get a badge buyers trust",
                        onVerify
                    )
                    AcDivider()
                    AcSwitchRow("\uD83D\uDD14", "Notifications", "Chats, offers and price drops", notifyOn) { onNotifications() }
                    AcDivider()
                    AcSwitchRow("\uD83C\uDF19", "Dark mode", "Easier on the eyes at night", CpDark.enabled) { toggleDark(context) }
                    AcDivider()
                    AcRow("\uD83D\uDCCD", "Change campus", campus, onCampus)
                }
            }
        }

        item {
            Entrance(4) {
                AcSection("Safety and support") {
                    AcRow("\uD83D\uDEAB", "Blocked people", "Manage who can message you", onBlocked)
                    if (isAdmin) {
                        AcDivider()
                        AcRow("\uD83D\uDEE1\uFE0F", "Admin panel", "Moderation and tools", onAdmin)
                    }
                    AcDivider()
                    AcRow("\uD83D\uDD12", "About and privacy", "", onAbout)
                }
            }
        }

        item {
            Entrance(5) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    GhostButton("Log out", { askLogout = true }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    GhostButton("Delete account", onDelete, Modifier.fillMaxWidth(), Danger)
                    Spacer(Modifier.height(14.dp))
                    Text("Campus Plug, $BUILD_LABEL", fontSize = 12.sp, color = TextSecondary)
                }
            }
        }
    }

    if (askLogout) {
        AlertDialog(
            onDismissRequest = { askLogout = false },
            containerColor = Surface1,
            title = { Text("Log out?", fontWeight = FontWeight.ExtraBold) },
            text = { Text("You can sign back in any time. Your listings and chats stay safe.", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    askLogout = false
                    auth.signOut()
                }) { Text("Log out", color = Danger, fontWeight = FontWeight.ExtraBold) }
            },
            dismissButton = { TextButton(onClick = { askLogout = false }) { Text("Stay") } }
        )
    }
}

@Composable
private fun AcHeader(name: String, campus: String, verified: Boolean, onEdit: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFFFE3C9), Color(0xFFFFB877))))
            .pressScale(onEdit, 0.98f)
            .padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Avatar(name, 64.dp)
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(name, modifier = Modifier.weight(1f, fill = false), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = Color(0xFF1D1521), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (verified) VerifiedMark(markSize = 18.dp)
            }
            Text("\uD83D\uDCCD " + campus, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF5C3A1E), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text(
                "Edit profile",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF1D1521),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun RowScope.AcStat(value: Int?, label: String, onClick: (() -> Unit)?) {
    val shown by animateIntAsState(value ?: 0, tween(600), label = "stat")
    val base = Modifier.weight(1f).card(RoundedCornerShape(20.dp))
    Column(
        (if (onClick != null) base.pressScale(onClick, 0.96f) else base).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(if (value == null) "-" else shown.toString(), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        Text(label, fontSize = 12.sp, color = TextSecondary)
    }
}

@Composable
private fun AcSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            title.uppercase(),
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = TextSecondary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp)
        )
        Column(Modifier.fillMaxWidth().card(RoundedCornerShape(24.dp))) { content() }
    }
}

@Composable
private fun AcDivider() {
    Box(Modifier.padding(start = 64.dp, end = 16.dp).fillMaxWidth().height(1.dp).background(Border))
}

@Composable
private fun AcIcon(emoji: String) {
    Box(
        Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Purple.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) { Text(emoji, fontSize = 18.sp) }
}

@Composable
private fun AcRow(emoji: String, label: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressScale(onClick, 0.99f).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AcIcon(emoji)
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
            if (sub.isNotBlank()) {
                Text(sub, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text("\u203A", color = TextSecondary, fontSize = 22.sp)
    }
}

@Composable
private fun AcSwitchRow(emoji: String, label: String, sub: String, checked: Boolean, onToggle: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AcIcon(emoji)
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
            Text(sub, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Switch(
            checked = checked,
            onCheckedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggle()
            },
            colors = SwitchDefaults.colors(checkedTrackColor = Purple, checkedThumbColor = Color.White)
        )
    }
}
