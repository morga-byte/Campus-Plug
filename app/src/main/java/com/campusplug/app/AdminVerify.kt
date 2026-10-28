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

data class VerifyRequest(val uid: String, val name: String, val accountEmail: String, val campus: String, val requestedAt: Long)

@Composable
fun VerifyTab(db: FirebaseFirestore) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var pending by remember { mutableStateOf(emptyList<VerifyRequest>()) }
    var verified by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val r1 = db.collection("verifyRequests").whereEqualTo("status", "pending").addSnapshotListener { snap, e ->
            if (e != null) {
                error = e.message
                return@addSnapshotListener
            }
            pending = snap?.documents.orEmpty().map {
                VerifyRequest(
                    it.id,
                    it.getString("name") ?: "Student",
                    it.getString("accountEmail") ?: "",
                    it.getString("campus") ?: "",
                    it.safeMillis("requestedAt")
                )
            }.sortedByDescending { it.requestedAt }
        }
        val r2 = db.collection("verifiedUsers").addSnapshotListener { snap, e ->
            if (e != null) return@addSnapshotListener
            verified = snap?.documents.orEmpty()
                .map { it.id to (it.getString("name") ?: "Student") }
                .sortedBy { it.second.lowercase() }
        }
        onDispose { r1.remove(); r2.remove() }
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        item { Text("Waiting for approval", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        if (pending.isEmpty()) {
            item { EmptyNote("📭", "No requests", "When a student taps Get verified, they show up here.") }
        }
        items(pending, key = { "p" + it.uid }) { r ->
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(r.name, 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.name, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.accountEmail, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(r.campus + " - " + timeAgo(r.requestedAt).lowercase(), fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdminPill("Approve", {
                        scope.launch {
                            try {
                                approveVerification(db, r.uid, r.name)
                                toast(context, "${r.name} is verified")
                            } catch (e: Exception) {
                                toast(context, e.message ?: "Couldn't approve.")
                            }
                        }
                    }, filled = true, color = Purple)
                    AdminPill("Reject", {
                        scope.launch {
                            try {
                                rejectVerification(db, r.uid)
                                toast(context, "Request rejected")
                            } catch (e: Exception) {
                                toast(context, e.message ?: "Couldn't reject.")
                            }
                        }
                    })
                }
            }
        }

        item { Text("Verified students (${verified.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        items(verified, key = { "v" + it.first }) { v ->
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Avatar(v.second, 42.dp)
                Spacer(Modifier.width(12.dp))
                Text(v.second, Modifier.weight(1f), fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AdminPill("Remove", {
                    scope.launch {
                        try {
                            revokeVerification(db, v.first)
                            toast(context, "${v.second} is no longer verified")
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Couldn't remove.")
                        }
                    }
                })
            }
        }
    }
}


// ---------- Stats (users and listings at a glance) ----------
