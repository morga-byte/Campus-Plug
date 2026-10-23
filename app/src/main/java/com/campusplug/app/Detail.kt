package com.campusplug.app

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The listing sheet: photo, title and price, seller, meet-up spot, safety note, actions. */
@Composable
fun DetailContent(
    l: Listing,
    mine: Boolean,
    isAdmin: Boolean,
    onMessage: () -> Unit,
    onSold: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit,
    onBlock: () -> Unit,
    onFeature: (Int) -> Unit,
    onUnfeature: () -> Unit,
    onProfile: () -> Unit = {},
    favorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onChangePrice: (Double) -> Unit = {},
    onTogglePause: () -> Unit = {},
    onRelist: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var priceDialog by remember { mutableStateOf(false) }
    var repostConfirm by remember { mutableStateOf(false) }
    var priceText by remember { mutableStateOf("") }
    val photoState = rememberLazyListState()
    var photoViewer by remember { mutableStateOf<Int?>(null) }

    Box(Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(26.dp)).background(Surface2)) {
        if (l.imageUrls.isEmpty()) {
            HeroTile(l.category, Modifier.fillMaxSize(), 100.sp)
        } else {
            LazyRow(state = photoState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(l.imageUrls) { i, u ->
                    RemoteImage(
                        u,
                        Modifier.fillParentMaxWidth().fillMaxHeight().pressScale({ photoViewer = i }, 1f),
                        1000,
                        800
                    )
                }
            }
        }
        if (l.imageUrls.size > 1) {
            Text(
                (photoState.firstVisibleItemIndex + 1).toString() + " / " + l.imageUrls.size,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(10.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        if (l.status == "sold") {
            Box(
                Modifier.matchParentSize().background(Color(0x8C140A14)),
                contentAlignment = Alignment.Center
            ) {
                Text("SOLD", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, letterSpacing = 2.sp)
            }
        }
        HeartBadge(favorite, onToggleFavorite, Modifier.align(Alignment.TopEnd).padding(12.dp), 42.dp)
        if (l.imageUrls.size > 1) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val current = photoState.firstVisibleItemIndex
                l.imageUrls.indices.forEach { i ->
                    Box(
                        Modifier
                            .size(if (i == current) 9.dp else 7.dp)
                            .clip(CircleShape)
                            .background(if (i == current) Purple else Color.White.copy(alpha = 0.85f))
                    )
                }
            }
        }
    }

    Text(
        l.title,
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        fontSize = 24.sp,
        fontWeight = FontWeight.ExtraBold,
        color = TextPrimary
    )
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                l.priceText(),
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Purple,
                maxLines = 1
            )
            if (l.priceDropped) {
                Text(
                    "Was " + formatPrice(l.oldPrice),
                    fontSize = 13.sp,
                    color = TextSecondary,
                    textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough
                )
            }
        }
        if (l.status == "sold") {
            InfoPill(closedWord(l.category), CardBg, TextSecondary)
        } else if (l.paused) {
            InfoPill("Paused", CardBg, TextSecondary)
        } else if (l.isService) {
            InfoPill("Service", CardBg, TextPrimary)
        } else if (l.status == "active" && l.hasStock) {
            InfoPill(if (l.quantity > 1) stockLabel(l.category, l.quantity) else "In stock", CardBg, TextPrimary)
        }
    }

    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (l.sellerCampus.isNotBlank()) InfoPill("\uD83D\uDCCD " + l.sellerCampus, CardBg, TextPrimary, Modifier.weight(1f, fill = false))
        InfoPill(l.category.substringBefore(' '), CardBg, TextPrimary)
        if (l.isFeatured && l.status != "sold") InfoPill("\u2605 Featured", Color(0xFFFFE08A), OnBrand)
        if (l.priceDropped && l.status != "sold") InfoPill("\u2193 Price dropped", Color(0xFFBFF3D3), OnBrand)
    }

    if (l.description.isNotBlank()) {
        Text("Description", modifier = Modifier.padding(top = 18.dp), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
        Text(
            l.description,
            modifier = Modifier.padding(top = 6.dp),
            fontSize = 15.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Medium,
            color = TextSecondary
        )
    }

    Text(if (l.isService) "Provider" else "Seller", modifier = Modifier.padding(top = 18.dp), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp).pressScale(onProfile, 0.98f).card(RoundedCornerShape(22.dp)).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(l.sellerName, 46.dp)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    if (mine) "You" else l.sellerName,
                    modifier = Modifier.weight(1f, fill = false),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (l.sellerId in LocalVerified.current) VerifiedMark()
            }
            Text(
                "Student \u2022 posted " + timeAgo(l.createdAt).lowercase(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            "View profile",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Purple,
            modifier = Modifier
                .border(1.dp, Purple.copy(alpha = 0.5f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }

    Lbl(when (l.kind) { Kind.SERVICE -> "Where to find them"; Kind.HOUSING -> "Where it is"; else -> "Meet-up spot" })
    Row { Chip("📍 " + l.location.ifBlank { "A public place on campus" }, true) {} }

    Spacer(Modifier.height(16.dp))
    SafeBanner(safetyText(l.category))
    Spacer(Modifier.height(16.dp))

    if (mine) {
        if (l.status != "sold") {
            if (l.isService) {
                PrimaryButton(if (l.paused) "Resume listing" else "Pause listing", onTogglePause, Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(
                    if (l.paused) "Paused: hidden from Home. Students you already chat with can still message you."
                    else "A service stays listed, so many students can ask. Pause it when you are fully booked.",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            } else {
                PrimaryButton(closeActionLabel(l.category), onSold, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(10.dp))
            GhostButton("Change price", { priceText = l.price.toLong().toString(); priceDialog = true }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
        }
        if (l.status == "sold") {
            PrimaryButton(
                if (l.kind == Kind.HOUSING) "Relist this room" else "Relist this item",
                { onRelist(false) },
                Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
        } else if (l.status == "active" && System.currentTimeMillis() - l.createdAt > 7L * 86_400_000L) {
            GhostButton("Repost to the top", { repostConfirm = true }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
        }
        GhostButton("Delete listing", { confirmDelete = true }, Modifier.fillMaxWidth(), Danger)
    } else {
        PrimaryButton(if (l.isService) "Chat about this service" else "Chat with seller", onMessage, Modifier.fillMaxWidth())
    }
    if (!mine) {
        Spacer(Modifier.height(10.dp))
        GhostButton(if (favorite) "Saved to favourites" else "Save to favourites", onToggleFavorite, Modifier.fillMaxWidth(), Purple)
    }
    if (l.status != "sold") {
        Spacer(Modifier.height(10.dp))
        GhostButton("Share on WhatsApp", { shareToWhatsApp(context, l) }, Modifier.fillMaxWidth())
    }

    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        Chip("More share options", false) { shareAnywhere(context, l) }
        if (!mine) Chip("Report", false) { onReport() }
        if (!mine) Chip("Block", false) { onBlock() }
    }

    if (isAdmin) {
        Lbl("Admin")
        Text(
            if (l.isFeatured) "This listing is featured." else "This listing is not featured.",
            color = TextSecondary,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Feature 7 days", false) { onFeature(7) }
            Chip("Feature 30 days", false) { onFeature(30) }
            if (l.isFeatured) Chip("Remove", false) { onUnfeature() }
        }
    }

    val openPhoto = photoViewer
    if (openPhoto != null) PhotoViewer(l.imageUrls, openPhoto) { photoViewer = null }

    if (repostConfirm) {
        AlertDialog(
            onDismissRequest = { repostConfirm = false },
            confirmButton = { TextButton(onClick = { repostConfirm = false; onRelist(true) }) { Text("Repost") } },
            dismissButton = { TextButton(onClick = { repostConfirm = false }) { Text("Cancel") } },
            title = { Text("Repost to the top?") },
            text = {
                Text(
                    "Your listing is posted again as new, and this one is removed. Your chats stay." +
                        if (l.isFeatured) " It will lose its Featured badge." else "",
                    fontSize = 14.sp
                )
            },
            containerColor = Surface1
        )
    }

    if (priceDialog) {
        val newPrice = priceText.toLongOrNull() ?: 0L
        AlertDialog(
            onDismissRequest = { priceDialog = false },
            confirmButton = {
                TextButton(
                    enabled = newPrice > 0L && newPrice.toDouble() != l.price,
                    onClick = { priceDialog = false; onChangePrice(newPrice.toDouble()) }
                ) { Text("Update price") }
            },
            dismissButton = { TextButton(onClick = { priceDialog = false }) { Text("Cancel") } },
            title = { Text("Change price") },
            text = {
                Column {
                    Text(
                        "Lowering the price tells students who saved this item.",
                        fontSize = 13.sp,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { v -> priceText = v.filter { it.isDigit() }.take(7) },
                        singleLine = true,
                        placeholder = { Text("Amount in KSh") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        shape = RoundedCornerShape(18.dp)
                    )
                }
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete listing", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Keep it") } },
            title = { Text("Delete this listing?") },
            text = { Text("It will be removed for everyone. This can't be undone.") },
            containerColor = Surface1
        )
    }
}

@Composable
private fun InfoPill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, Brush.verticalGradient(listOf(GlassEdgeTop, GlassEdgeBottom)), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}
