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

data class DeletionReq(val id: String, val uid: String, val urls: List<String>, val requestedAt: Long, val done: Boolean)

@Composable
fun DeletionsTab(db: FirebaseFirestore) {
    val context = LocalContext.current
    var reqs by remember { mutableStateOf(emptyList<DeletionReq>()) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val reg = db.collection("deletionRequests")
            .orderBy("requestedAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                reqs = snap?.documents.orEmpty().map {
                    DeletionReq(
                        it.id,
                        it.getString("uid") ?: "",
                        (it.get("imageUrls") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                        it.safeMillis("requestedAt"),
                        it.getBoolean("done") ?: false
                    )
                }
            }
        onDispose { reg.remove() }
    }

    val waiting = reqs.filter { !it.done }
    val doneCount = reqs.count { it.done }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        item { Text("Waiting (${waiting.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary) }
        item {
            Text(
                "When someone deletes their account, their photos stay on the image host. Tap Copy photo links, delete those photos in Cloudinary's Media Library, then tap Mark done.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = TextSecondary
            )
        }
        if (waiting.isEmpty()) {
            item { EmptyNote("✅", "Nothing to clean up", "Deleted accounts with photos show up here.") }
        }
        items(waiting, key = { it.id }) { r ->
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp)) {
                Text(
                    "Deleted account - " + r.urls.size + (if (r.urls.size == 1) " photo" else " photos"),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    "id " + r.uid.take(6) + " - " + timeAgo(r.requestedAt).lowercase(),
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.urls.isNotEmpty()) {
                        AdminPill("Copy photo links", {
                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("photo links", r.urls.joinToString("\n")))
                            toast(context, "Links copied")
                        })
                    }
                    AdminPill("Mark done", {
                        db.collection("deletionRequests").document(r.id).update("done", true)
                            .addOnFailureListener { toast(context, it.message ?: "Couldn't update it.") }
                    }, filled = true, color = Purple)
                }
            }
        }
        if (doneCount > 0) {
            item { Text("Done: $doneCount", fontSize = 12.sp, color = TextSecondary) }
        }
    }
}

// ---------- Notices (announcement banner and forced update) ----------
