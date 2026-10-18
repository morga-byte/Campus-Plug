package com.campusplug.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.firestore.FirebaseFirestore

/** Settings the admin controls from the Notices tab. Stored in one Firestore document: config/app. */
data class AppConfig(
    val loaded: Boolean = false,
    val noticeOn: Boolean = false,
    val noticeText: String = "",
    val noticeId: Long = 0L,
    val minVersion: Long = 0L,
    val updateMessage: String = "",
    val updateUrl: String = ""
)

@Composable
fun rememberAppConfig(): AppConfig {
    val db = remember { FirebaseFirestore.getInstance() }
    var cfg by remember { mutableStateOf(AppConfig()) }
    DisposableEffect(Unit) {
        val reg = db.collection("config").document("app").addSnapshotListener { snap, e ->
            if (e != null) return@addSnapshotListener
            cfg = if (snap != null && snap.exists()) {
                AppConfig(
                    loaded = true,
                    noticeOn = snap.getBoolean("noticeOn") ?: false,
                    noticeText = snap.getString("noticeText") ?: "",
                    noticeId = snap.getLong("noticeId") ?: 0L,
                    minVersion = snap.getLong("minVersion") ?: 0L,
                    updateMessage = snap.getString("updateMessage") ?: "",
                    updateUrl = snap.getString("updateUrl") ?: ""
                )
            } else {
                AppConfig(loaded = true)
            }
        }
        onDispose { reg.remove() }
    }
    return cfg
}

/** The versionCode of the installed app (the number in build.gradle). */
@Suppress("DEPRECATION")
fun appVersionCode(context: Context): Long = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
} catch (e: Exception) {
    0L
}

/** A dismissible banner at the top of the app. Comes back only when the admin publishes a new one. */
@Composable
fun AnnouncementBar(config: AppConfig) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("cp", Context.MODE_PRIVATE) }
    var dismissed by remember { mutableStateOf(prefs.getLong("notice_dismissed", 0L)) }
    if (!config.noticeOn || config.noticeText.isBlank() || dismissed == config.noticeId) return
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Purple.copy(alpha = 0.14f))
            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("📢", fontSize = 16.sp)
        Spacer(Modifier.width(8.dp))
        Text(
            config.noticeText,
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Text(
            "✕",
            fontSize = 16.sp,
            color = TextSecondary,
            modifier = Modifier
                .pressScale({
                    prefs.edit().putLong("notice_dismissed", config.noticeId).apply()
                    dismissed = config.noticeId
                }, 0.9f)
                .padding(12.dp)
        )
    }
}

/** Full-screen block shown to phones older than the minimum version the admin set. */
@Composable
fun UpdateRequiredScreen(config: AppConfig) {
    val context = LocalContext.current
    val noRipple = remember { MutableInteractionSource() }
    Column(
        Modifier
            .fillMaxSize()
            .background(Background)
            .clickable(interactionSource = noRipple, indication = null) {}
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("⬆️", fontSize = 56.sp)
        Spacer(Modifier.height(14.dp))
        Text("Update required", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        Spacer(Modifier.height(8.dp))
        Text(
            config.updateMessage.ifBlank { "A new version of Campus Plug is ready. Please update to keep using the app." },
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        if (config.updateUrl.startsWith("http")) {
            PrimaryButton("Update now", {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(config.updateUrl)))
                } catch (e: Exception) {
                    toast("Couldn't open the link.")
                }
            }, Modifier.fillMaxWidth())
        }
    }
}
