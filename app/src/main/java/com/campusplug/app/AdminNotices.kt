package com.campusplug.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch

@Composable
fun NoticesTab(db: FirebaseFirestore) {
    val context = LocalContext.current
    val config = rememberAppConfig()
    val current = remember { appVersionCode(context) }
    var text by remember { mutableStateOf("") }
    var minText by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var seeded by remember { mutableStateOf(false) }

    LaunchedEffect(config.loaded) {
        if (config.loaded && !seeded) {
            text = config.noticeText
            minText = if (config.minVersion > 0L) config.minVersion.toString() else ""
            message = config.updateMessage
            link = config.updateUrl
            seeded = true
        }
    }

    fun save(data: Map<String, Any>, done: String) {
        db.collection("config").document("app").set(data, com.google.firebase.firestore.SetOptions.merge())
            .addOnSuccessListener { toast(context, done) }
            .addOnFailureListener { toast(context, it.message ?: "Couldn't save.") }
    }

    LazyColumn(
        Modifier.imePadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Announcement", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        item {
            Text(
                if (config.noticeOn && config.noticeText.isNotBlank()) "Live now: " + config.noticeText else "Nothing is showing right now.",
                fontSize = 12.sp,
                color = TextSecondary
            )
        }
        item {
            OutlinedTextField(
                value = text,
                onValueChange = { if (it.length <= 160) text = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("e.g. Hostel season is here. Post your rooms free!") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminPill("Publish", {
                    if (text.isBlank()) {
                        toast(context, "Type the announcement first")
                    } else {
                        save(
                            mapOf("noticeOn" to true, "noticeText" to text.trim(), "noticeId" to System.currentTimeMillis()),
                            "Announcement is live"
                        )
                    }
                }, filled = true, color = Purple)
                AdminPill("Turn off", { save(mapOf("noticeOn" to false), "Announcement turned off") })
            }
        }

        item { Text("Force an update", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        item {
            Text(
                "This phone has version code $current. Phones below the number you set see an Update screen and cannot use the app. You are never blocked. Only apps that already include this feature are affected.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = TextSecondary
            )
        }
        item {
            OutlinedTextField(
                value = minText,
                onValueChange = { if (it.length <= 6 && it.all { c -> c.isDigit() }) minText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Minimum version code") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        item {
            OutlinedTextField(
                value = message,
                onValueChange = { if (it.length <= 160) message = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Message (optional)") },
                minLines = 2,
                maxLines = 3,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        item {
            OutlinedTextField(
                value = link,
                onValueChange = { link = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Download link (https://...)") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AdminPill("Save", {
                    val n = minText.toLongOrNull() ?: 0L
                    if (link.isNotBlank() && !link.startsWith("https://")) {
                        toast(context, "The link must start with https://")
                    } else if (n <= 0L) {
                        toast(context, "Type a version code, or tap Switch off")
                    } else {
                        save(
                            mapOf("minVersion" to n, "updateMessage" to message.trim(), "updateUrl" to link),
                            "Saved. Phones below $n will be asked to update."
                        )
                    }
                }, filled = true, color = Purple)
                AdminPill("Switch off", {
                    minText = ""
                    save(mapOf("minVersion" to 0L), "Forced update is off")
                })
            }
        }
    }
}
