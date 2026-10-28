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
fun DealsTab(db: FirebaseFirestore, campus: String) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var deals by remember { mutableStateOf(emptyList<BrandDeal>()) }
    var error by remember { mutableStateOf<String?>(null) }

    var brand by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var sub by remember { mutableStateOf("") }
    var big by remember { mutableStateOf("") }
    var button by remember { mutableStateOf("View deal") }
    var link by remember { mutableStateOf("") }
    var days by remember { mutableStateOf(14) }
    var allCampuses by remember { mutableStateOf(true) }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var posting by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) photo = uri
    }

    DisposableEffect(Unit) {
        val reg = db.collection("brandDeals")
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    error = e.message
                    return@addSnapshotListener
                }
                deals = snap?.documents.orEmpty().map { it.toDeal() }.sortedByDescending { it.createdAt }
            }
        onDispose { reg.remove() }
    }

    fun publish() {
        if (brand.isBlank()) { formError = "Add the brand name."; return }
        if (title.isBlank()) { formError = "Add a headline."; return }
        if (!link.trim().startsWith("https://")) { formError = "The link must start with https://"; return }
        posting = true
        formError = null
        scope.launch {
            var imageUrl = ""
            val p = photo
            if (p != null) {
                val uploaded = uploadImage(context, p)
                if (uploaded == null) {
                    posting = false
                    formError = "Couldn't upload the photo. " + lastUploadError
                    return@launch
                }
                imageUrl = uploaded
            }
            val expires = Timestamp(java.util.Date(System.currentTimeMillis() + days * 86_400_000L))
            val data = hashMapOf<String, Any>(
                "brand" to brand.trim(),
                "title" to title.trim(),
                "sub" to sub.trim(),
                "big" to big.trim(),
                "button" to button.trim().ifBlank { "View deal" },
                "linkUrl" to link.trim(),
                "imageUrl" to imageUrl,
                "campus" to (if (allCampuses) "ALL" else campus),
                "active" to true,
                "expiresAt" to expires,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("brandDeals").add(data)
                .addOnSuccessListener {
                    posting = false
                    brand = ""; title = ""; sub = ""; big = ""; button = "View deal"; link = ""; photo = null
                    toast(context, "Brand deal is live")
                }
                .addOnFailureListener {
                    posting = false
                    formError = it.message ?: "Couldn't publish the deal."
                }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp), 0.72f).padding(16.dp)) {
                Text("New brand deal", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                Text(
                    "Shows as a Sponsored slide in the Home banner.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
                Spacer(Modifier.height(12.dp))
                DealField(brand, { brand = it }, "Brand name")
                DealField(title, { title = it }, "Headline, for example Student data bundles")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { DealField(sub, { sub = it }, "Small text (Get)") }
                    Box(Modifier.weight(1f)) { DealField(big, { big = it }, "Big text (10% off)") }
                }
                DealField(button, { button = it }, "Button text")
                DealField(link, { link = it }, "Link (must start with https://)")

                Spacer(Modifier.height(6.dp))
                Text("Runs for", fontSize = 12.sp, color = TextSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(7, 14, 30).forEach { d -> Chip("$d days", days == d) { days = d } }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("All campuses", allCampuses) { allCampuses = true }
                    Chip("Only my campus", !allCampuses) { allCampuses = false }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val p = photo
                    if (p != null) {
                        LocalImage(p, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
                        Spacer(Modifier.width(10.dp))
                        AdminPill("Remove photo", { photo = null }, color = Danger)
                    } else {
                        AdminPill("Add banner photo", { picker.launch("image/*") })
                    }
                }
                if (formError != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(formError!!, color = Danger, fontSize = 13.sp)
                }
                Spacer(Modifier.height(14.dp))
                PrimaryButton("Publish deal", { publish() }, Modifier.fillMaxWidth(), loading = posting)
            }
        }

        if (error != null) item { Text(error!!, color = Danger, fontSize = 13.sp) }
        if (deals.isEmpty()) {
            item { EmptyNote("🎁", "No brand deals yet", "Create one above and it appears on Home right away.") }
        }
        items(deals, key = { it.id }) { d ->
            val now = System.currentTimeMillis()
            val live = d.active && d.expiresAt > now
            val daysLeft = ((d.expiresAt - now) / 86_400_000L).coerceAtLeast(0)
            Row(
                Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), 0.72f).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(d.brand, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(d.title, fontSize = 13.sp, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        (if (live) "Live, $daysLeft days left" else "Expired") + ", " + (if (d.campus == "ALL") "all campuses" else d.campus),
                        fontSize = 11.sp,
                        color = if (live) PurpleLight else TextSecondary
                    )
                }
                AdminPill("Delete", {
                    scope.launch {
                        try {
                            db.collection("brandDeals").document(d.id).delete().awaitTask()
                            toast(context, "Deal deleted")
                        } catch (e: Exception) {
                            toast(context, e.message ?: "Couldn't delete.")
                        }
                    }
                }, color = Danger)
            }
        }
    }
}

@Composable
private fun DealField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )
}


// ---------- Verify (approve student badges) ----------
