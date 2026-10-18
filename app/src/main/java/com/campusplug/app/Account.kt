package com.campusplug.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser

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
    onVerify: () -> Unit = {}
) {
    val context = LocalContext.current
    val name = user.displayName?.takeIf { it.isNotBlank() } ?: "Student"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Account", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary) }

        item {
            Row(
                Modifier.fillMaxWidth().card(RoundedCornerShape(24.dp)).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(name, 56.dp)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(name, modifier = Modifier.weight(1f, fill = false), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (verified) VerifiedMark(markSize = 18.dp)
                    }
                    Text(campus, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Purple, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(user.email ?: "", fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        item { AccountRow("📦", "Your listings", "", onYourListings) }
        item { AccountRow(if (verified) "✅" else "🎓", "Verified student", if (verified) "Verified" else "Get badge", onVerify) }
        item { AccountRow("✏️", "Your name", name, onEditName) }
        item { AccountRow("🌙", "Dark mode", if (CpDark.enabled) "On" else "Off") { toggleDark(context) } }
        item { AccountRow("🔔", "Notifications", if (notifyOn) "On" else "Off", onNotifications) }
        item { AccountRow("📍", "Change campus", "", onCampus) }
        item { AccountRow("🚫", "Blocked people", "", onBlocked) }
        if (isAdmin) item { AccountRow("🛡️", "Admin panel", "", onAdmin) }
        item { AccountRow("🔒", "About and privacy", "", onAbout) }

        item {
            Spacer(Modifier.height(8.dp))
            GhostButton("Log out", { auth.signOut() }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            GhostButton("Delete account", onDelete, Modifier.fillMaxWidth(), Danger)
            Spacer(Modifier.height(12.dp))
            Text("Campus Plug, $BUILD_LABEL", fontSize = 12.sp, color = TextSecondary)
        }
    }
}

@Composable
private fun AccountRow(emoji: String, label: String, value: String, onClick: () -> Unit) {
    ListRow(onClick = onClick) {
        Text(emoji, fontSize = 22.sp)
        Text(label, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
        if (value.isNotBlank()) {
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
        }
        Text("›", color = TextSecondary, fontSize = 20.sp)
    }
}
