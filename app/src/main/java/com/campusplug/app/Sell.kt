package com.campusplug.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

/** The "New listing" sheet. */
@Composable
fun SellContent(campus: String, me: FirebaseUser, onDone: () -> Unit) {
    val db = remember { FirebaseFirestore.getInstance() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("1") }
    var category by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var spot by remember { mutableStateOf("") }
    var photos by remember { mutableStateOf(emptyList<Uri>()) }
    var loading by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null && photos.size < 3) photos = photos + uri
    }

    fun post() {
        val p = price.toDoubleOrNull()
        if (photos.isEmpty()) { toast("Add at least one photo"); return }
        if (category.isBlank()) { toast("Choose a category"); return }
        if (title.isBlank()) { toast("Add a name for your item"); return }
        if (p == null || p <= 0.0) { toast("Enter a price above zero"); return }
        val countable = category !in NO_STOCK_CATEGORIES
        val q = if (countable) (quantity.toIntOrNull() ?: 0) else 1
        if (q < 1) {
            toast(if (category == "Accommodation") "Enter how many rooms are available (at least 1)" else "Enter how many you have (at least 1)")
            return
        }
        if (spot.isBlank()) { toast("Choose a meet-up spot"); return }

        loading = true
        scope.launch {
            val urls = mutableListOf<String>()
            for (uri in photos) {
                val url = uploadImage(context, uri)
                if (url == null) {
                    loading = false
                    toast("Couldn't upload a photo. " + lastUploadError)
                    return@launch
                }
                urls.add(url)
            }
            val listing = hashMapOf<String, Any>(
                "title" to title.trim(),
                "price" to p,
                "quantity" to q,
                "category" to category,
                "description" to description.trim(),
                "location" to spot,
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
                    toast("Listing posted")
                    onDone()
                }
                .addOnFailureListener {
                    loading = false
                    toast(it.message ?: "Couldn't post the listing. Try again.")
                }
        }
    }

    Text("New listing", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)

    Lbl("Photos (add at least 1, up to 3)")
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        photos.forEachIndexed { i, uri ->
            Box(Modifier.size(92.dp)) {
                LocalImage(uri, Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)))
                Text(
                    "✕",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0x99140A14))
                        .clickable { photos = photos.filterIndexed { j, _ -> j != i } }
                        .wrapContentSize(Alignment.Center)
                )
            }
        }
        if (photos.size < 3) {
            Column(
                Modifier
                    .size(92.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CardBg)
                    .dashedBorder(Purple, 20.dp)
                    .clickable { picker.launch("image/*") },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("＋", fontSize = 26.sp, color = Purple, fontWeight = FontWeight.Bold)
                Text("Add photo", fontSize = 11.sp, color = Purple, fontWeight = FontWeight.Bold)
            }
        }
    }

    Lbl("Category")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(CATEGORIES) { c ->
            Chip("${categoryStyle(c).emoji} $c", category == c) { category = c }
        }
    }

    Lbl("What are you selling?")
    OutlinedTextField(
        value = title,
        onValueChange = { if (it.length <= 60) title = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("e.g. Arsenal home jersey") },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )
    Text(
        "${title.length}/60",
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        fontSize = 12.sp,
        color = TextSecondary,
        textAlign = androidx.compose.ui.text.style.TextAlign.End
    )

    Lbl("Price (KSh)")
    OutlinedTextField(
        value = price,
        onValueChange = { v ->
            val digits = v.filter { it.isDigit() }
            if (digits.length <= 7) price = digits
        },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("e.g. 700") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )

    if (category !in NO_STOCK_CATEGORIES) {
        Lbl(if (category == "Accommodation") "How many rooms are available?" else "How many do you have?")
        OutlinedTextField(
            value = quantity,
            onValueChange = { v ->
                val digits = v.filter { it.isDigit() }
                if (digits.length <= 3) quantity = digits
            },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("e.g. 1") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = fieldColors()
        )
    } else {
        Text(
            "Services aren't counted, so there's no stock number to enter.",
            fontSize = 13.sp,
            color = TextSecondary,
            modifier = Modifier.padding(top = 14.dp)
        )
    }

    Lbl("Description")
    OutlinedTextField(
        value = description,
        onValueChange = { if (it.length <= 400) description = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Condition, size, what's included") },
        minLines = 3,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )

    Lbl("Meet-up spot")
    SPOTS.chunked(2).forEach { r ->
        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            r.forEach { s -> Chip("📍 $s", spot == s) { spot = s } }
        }
    }

    Spacer(Modifier.height(12.dp))
    PrimaryButton("Post listing", { post() }, Modifier.fillMaxWidth(), loading = loading)
}
