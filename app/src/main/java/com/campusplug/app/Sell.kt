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
    var dealType by remember { mutableStateOf(DEAL_SELL) }
    var swapFor by remember { mutableStateOf("") }
    var priceUnit by remember { mutableStateOf("") }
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
        val deal = if (canGiveOrSwap(category)) dealType else DEAL_SELL
        if (deal == DEAL_SWAP && swapFor.isBlank()) { toast("Say what you would like in return"); return }
        if (deal == DEAL_SELL && (p == null || p <= 0.0)) { toast("Enter a price above zero"); return }
        val countable = category !in NO_STOCK_CATEGORIES
        val q = if (countable) (quantity.toIntOrNull() ?: 0) else 1
        if (q < 1) {
            toast(if (category == "Accommodation") "Enter how many rooms are available (at least 1)" else "Enter how many you have (at least 1)")
            return
        }
        if (spot.isBlank()) { toast("Pick or type a meet-up spot"); return }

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
                "price" to (if (deal == DEAL_SELL) (p ?: 0.0) else 0.0),
                "quantity" to q,
                "category" to category,
                "description" to description.trim(),
                "location" to spot.trim(),
                "imageUrls" to urls,
                "sellerId" to me.uid,
                "sellerName" to (me.displayName?.takeIf { it.isNotBlank() } ?: "Student"),
                "sellerUniversityId" to campus,
                "visibleToUniversities" to listOf(campus),
                "crossUniversity" to false,
                "status" to "active",
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (priceUnit.isNotBlank()) listing["priceUnit"] = priceUnit
            if (deal != DEAL_SELL) listing["dealType"] = deal
            if (deal == DEAL_SWAP) listing["swapFor"] = swapFor.trim()
            db.collection("listings").add(listing)
                .addOnSuccessListener {
                    Track.event("listing_posted", "category" to category)
                    loading = false
                    toast("Listing posted")
                    onDone()
                }
                .addOnFailureListener {
                    Track.problem("listing_post_failed", it)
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

    Lbl("What are you selling?")
    OutlinedTextField(
        value = title,
        onValueChange = { if (it.length <= 60) title = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(when (kindOf(category)) { Kind.SERVICE -> "e.g. Laundry and ironing"; Kind.HOUSING -> "e.g. Single room near Main gate"; else -> "e.g. Arsenal home jersey" }) },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )

    Lbl("Category")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(CATEGORIES) { c ->
            Chip(c, category == c) { category = c; priceUnit = defaultUnit(c); if (!canGiveOrSwap(c)) dealType = DEAL_SELL }
        }
    }
    if (kindOf(category) == Kind.SERVICE) {
        Spacer(Modifier.height(6.dp))
        Text(
            "A service stays listed, so many students can ask. You can pause it when you are fully booked.",
            fontSize = 12.sp,
            color = TextSecondary
        )
    }
    if (canGiveOrSwap(category)) {
        Lbl("How are you letting it go?")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Sell", dealType == DEAL_SELL) { dealType = DEAL_SELL }
            Chip("\uD83C\uDF81 Give away free", dealType == DEAL_FREE) { dealType = DEAL_FREE }
            Chip("\uD83D\uDD04 Swap", dealType == DEAL_SWAP) { dealType = DEAL_SWAP }
        }
        if (dealType == DEAL_SWAP) {
            Lbl("What would you like in return?")
            OutlinedTextField(
                value = swapFor,
                onValueChange = { if (it.length <= 60) swapFor = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("e.g. A scientific calculator") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = fieldColors()
            )
        }
        Spacer(Modifier.height(4.dp))
    }
    val showPrice = !canGiveOrSwap(category) || dealType == DEAL_SELL
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
        if (showPrice) Column(Modifier.weight(1f)) {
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
        }
        if (category !in NO_STOCK_CATEGORIES) {
            Column(Modifier.width(150.dp)) {
                Lbl(if (category == "Accommodation") "Rooms" else "In stock")
                val qn = quantity.toIntOrNull() ?: 1
                Row(
                    Modifier.fillMaxWidth().height(56.dp).card(RoundedCornerShape(18.dp), shadow = false),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "\u2212", color = Purple, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).clickable { quantity = (qn - 1).coerceAtLeast(1).toString() }.wrapContentSize(Alignment.Center)
                    )
                    Text(qn.toString(), color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "+", color = Purple, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).clickable { quantity = (qn + 1).coerceAtMost(999).toString() }.wrapContentSize(Alignment.Center)
                    )
                }
            }
        }
    }

    if (unitOptions(category).isNotEmpty()) {
        Lbl("The price is")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(unitOptions(category)) { u -> Chip(u, priceUnit == u) { priceUnit = u } }
        }
    }

    Lbl(when (kindOf(category)) { Kind.SERVICE -> "Where you offer it"; Kind.HOUSING -> "Nearest spot on campus"; else -> "Meet-up spot" })
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(SPOTS) { s -> Chip(s, spot.trim().equals(s, ignoreCase = true)) { spot = s } }
    }
    Spacer(Modifier.height(10.dp))
    OutlinedTextField(
        value = spot,
        onValueChange = { if (it.length <= 40) spot = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Or type your own spot, e.g. Hostel B gate") },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )

    Lbl("Description")
    OutlinedTextField(
        value = description,
        onValueChange = { if (it.length <= 400) description = it },
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(when (kindOf(category)) { Kind.SERVICE -> "What you offer, your hours, how to book"; Kind.HOUSING -> "Rent, deposit, what is included, rules"; else -> "Condition, size, what's included" }) },
        minLines = 3,
        shape = RoundedCornerShape(18.dp),
        colors = fieldColors()
    )

    Spacer(Modifier.height(16.dp))
    PrimaryButton("Post listing", { post() }, Modifier.fillMaxWidth(), loading = loading)
}
