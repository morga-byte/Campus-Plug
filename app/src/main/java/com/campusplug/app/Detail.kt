package com.campusplug.app

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    onProfile: () -> Unit = {}
) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    val photoState = rememberLazyListState()

    fun share() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Check out \"${l.title}\" for ${formatPrice(l.price)} on Campus Plug.")
        }
        context.startActivity(Intent.createChooser(send, "Share listing"))
    }

    Box(Modifier.fillMaxWidth().height(240.dp).clip(RoundedCornerShape(26.dp)).background(Surface2)) {
        if (l.imageUrls.isEmpty()) {
            HeroTile(l.category, Modifier.fillMaxSize(), 100.sp)
        } else {
            LazyRow(state = photoState, modifier = Modifier.fillMaxSize()) {
                items(l.imageUrls) { u ->
                    RemoteImage(u, Modifier.fillParentMaxWidth().fillMaxHeight(), 1000, 800)
                }
            }
        }
        if (l.status == "sold") {
            Box(
                Modifier.matchParentSize().background(Color(0x8C140A14)),
                contentAlignment = Alignment.Center
            ) {
                Text("SOLD", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, letterSpacing = 2.sp)
            }
        }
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

    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            l.title,
            modifier = Modifier.weight(1f),
            fontSize = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = TextPrimary
        )
        Spacer(Modifier.width(10.dp))
        Text(formatPrice(l.price), fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Purple, maxLines = 1)
    }
    if (l.status == "active" && l.hasStock && l.quantity > 1) {
        Text(
            stockLabel(l.category, l.quantity),
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = TextSecondary,
            modifier = Modifier.padding(top = 4.dp)
        )
    }

    if (l.description.isNotBlank()) {
        Text(
            l.description,
            modifier = Modifier.padding(top = 8.dp),
            fontSize = 15.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Medium,
            color = TextSecondary
        )
    }

    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp).pressScale(onProfile, 0.98f).card(RoundedCornerShape(20.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(l.sellerName, 44.dp)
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
                "Posted " + timeAgo(l.createdAt).lowercase(),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary
            )
            Text("View profile and ratings ›", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PurpleLight)
        }
        if (!mine) Chip("Block", false) { onBlock() }
    }

    Lbl("Meet-up spot")
    Row { Chip("📍 " + l.location.ifBlank { "A public place on campus" }, true) {} }

    Spacer(Modifier.height(16.dp))
    SafeBanner("Meet in a public place on campus. Check the item first and pay only when you have it.")
    Spacer(Modifier.height(16.dp))

    if (mine) {
        PrimaryButton("Mark as sold", onSold, Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        GhostButton("Delete listing", { confirmDelete = true }, Modifier.fillMaxWidth(), Danger)
    } else {
        PrimaryButton("Message seller", onMessage, Modifier.fillMaxWidth())
    }

    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        Chip("Share", false) { share() }
        if (!mine) Chip("Report", false) { onReport() }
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
