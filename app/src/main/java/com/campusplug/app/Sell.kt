package com.campusplug.app

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

@Composable
fun SellScreen(campus: String, me: FirebaseUser, onDone: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var photos by remember { mutableStateOf(emptyList<Uri>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && photos.size < 3) photos = photos + uri
    }

    fun post() {
        val p = price.toDoubleOrNull()
        if (title.isBlank()) { error = "Add a name for your item."; return }
        if (p == null || p <= 0.0) { error = "Enter a price above zero."; return }
        if (category.isBlank()) { error = "Pick a category."; return }

        loading = true
        error = null
        scope.launch {
            val urls = mutableListOf<String>()
            for (uri in photos) {
                val url = uploadImage(context, uri)
                if (url == null) {
                    loading = false
                    error = "Couldn't upload a photo. " + lastUploadError
                    return@launch
                }
                urls.add(url)
            }
            val listing = hashMapOf<String, Any>(
                "title" to title.trim(),
                "price" to p,
                "category" to category,
                "description" to description.trim(),
                "location" to location.trim(),
                "imageUrls" to urls,
                "sellerId" to me.uid,
                "sellerName" to (me.displayName?.takeIf { it.isNotBlank() } ?: "Student"),
                "sellerUniversityId" to campus,
                "visibleToUniversities" to listOf(campus),
                "crossUniversity" to false,
                "status" to "active",
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("listings").add(listing)
                .addOnSuccessListener {
                    loading = false
                    Toast.makeText(context, "Listing posted", Toast.LENGTH_SHORT).show()
                    onDone()
                }
                .addOnFailureListener {
                    loading = false
                    error = it.message ?: "Couldn't post the listing. Try again."
                }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        Row(Modifier.padding(top = 14.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(Surface1).clickable(onClick = onDone),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = TextPrimary) }
            Spacer(Modifier.width(14.dp))
            Text("New listing", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextPrimary, letterSpacing = (-0.4).sp)
        }

        // Live preview so the seller sees how the listing will look.
        val previewShape = RoundedCornerShape(16.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(previewShape)
                .background(Surface1)
                .border(1.dp, GlassBorder, previewShape),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (photos.isNotEmpty()) {
                LocalImage(photos.first(), Modifier.size(84.dp))
            } else {
                HeroTile(category.ifBlank { "Other" }, Modifier.size(84.dp), 34.sp)
            }
            Column(Modifier.padding(14.dp)) {
                Text(
                    title.ifBlank { "Your item" },
                    color = if (title.isBlank()) TextSecondary else TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                PriceSticker(price.toDoubleOrNull() ?: 0.0)
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("Photos (optional, up to 3)", color = TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            photos.forEachIndexed { i, uri ->
                Box(Modifier.size(88.dp)) {
                    LocalImage(uri, Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)))
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .clickable { photos = photos.filterIndexed { j, _ -> j != i } },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Remove photo", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }
            if (photos.size < 3) {
                val addShape = RoundedCornerShape(14.dp)
                Column(
                    Modifier
                        .size(88.dp)
                        .clip(addShape)
                        .background(Surface1)
                        .border(1.dp, Border, addShape)
                        .clickable { picker.launch("image/*") },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = PurpleLight)
                    Text("Add photo", fontSize = 11.sp, color = TextSecondary)
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("Category", color = TextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(CATEGORIES) { c ->
                Chip("${categoryStyle(c).emoji} $c", category == c) { category = c; error = null }
            }
        }

        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = title,
            onValueChange = { if (it.length <= 60) { title = it; error = null } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("What are you selling?") },
            supportingText = { Text("${title.length}/60", color = TextSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors()
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = price,
            onValueChange = { v ->
                val digits = v.filter { it.isDigit() }
                if (digits.length <= 7) { price = digits; error = null }
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Price") },
            prefix = { Text("KSh ", color = TextSecondary) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = description,
            onValueChange = { if (it.length <= 400) description = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Description") },
            placeholder = { Text("Condition, size, what's included") },
            supportingText = { Text("${description.length}/400", color = TextSecondary) },
            minLines = 3,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors()
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = location,
            onValueChange = { if (it.length <= 40) location = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Where on campus (optional)") },
            placeholder = { Text("Hostel, gate, library") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = fieldColors()
        )

        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                error!!,
                color = Danger,
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Danger.copy(alpha = 0.12f))
                    .padding(12.dp)
            )
        }

        Spacer(Modifier.height(20.dp))
        PrimaryButton(
            text = "Post listing",
            loading = loading,
            modifier = Modifier.fillMaxWidth(),
            onClick = { post() }
        )
        if (loading && photos.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Uploading photos, this can take a moment on mobile data.", color = TextSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}
