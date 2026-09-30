package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DetailScreen(
    l: Listing,
    mine: Boolean,
    onBack: () -> Unit,
    onMessage: () -> Unit,
    onSold: () -> Unit,
    onDelete: () -> Unit,
    onReport: (String) -> Unit,
    isAdmin: Boolean = false,
    onFeature: (Int) -> Unit = {},
    onUnfeature: () -> Unit = {}
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Box {
                if (l.imageUrls.isEmpty()) {
                    HeroTile(l.category, Modifier.fillMaxWidth().height(260.dp), 96.sp)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(l.imageUrls) { u ->
                            RemoteImage(
                                u,
                                Modifier.fillParentMaxWidth(if (l.imageUrls.size > 1) 0.9f else 1f).height(260.dp),
                                1000,
                                700
                            )
                        }
                    }
                }
                Box(
                    Modifier
                        .padding(16.dp)
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f))
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                PriceSticker(
                    l.price,
                    Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 20.dp),
                    big = true
                )
            }

            Column(Modifier.padding(20.dp)) {
                Text(
                    l.title,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    letterSpacing = (-0.4).sp
                )
                Spacer(Modifier.height(4.dp))
                Text(l.category.ifBlank { "Other" }, fontSize = 14.sp, color = TextSecondary)

                Spacer(Modifier.height(20.dp))
                val shape = RoundedCornerShape(16.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(Surface1)
                        .border(1.dp, GlassBorder, shape)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(l.sellerName, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            if (mine) "You" else l.sellerName,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text("Posted ${timeAgo(l.createdAt).lowercase()}", fontSize = 12.sp, color = TextSecondary)
                    }
                }

                if (l.location.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = PurpleLight, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(l.location, color = TextPrimary, fontSize = 14.sp)
                    }
                }

                if (l.description.isNotBlank()) {
                    Spacer(Modifier.height(20.dp))
                    Text("Description", fontWeight = FontWeight.SemiBold, color = TextPrimary, fontSize = 16.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(l.description, color = TextSecondary, fontSize = 15.sp, lineHeight = 22.sp)
                }

                Spacer(Modifier.height(24.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(Surface2)
                        .padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = Amber, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Meet in a public place on campus. Pay only after you've checked the item.",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
                if (!mine) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { showReport = true }) {
                        Text("Report this listing", color = TextSecondary, fontSize = 13.sp)
                    }
                }
                if (isAdmin) {
                    Spacer(Modifier.height(20.dp))
                    Text("Admin", fontWeight = FontWeight.SemiBold, color = TextPrimary, fontSize = 16.sp)
                    Spacer(Modifier.height(4.dp))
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
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .background(Surface1)
                .navigationBarsPadding()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (mine) {
                PrimaryButton("Mark as sold", onSold, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, Danger.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .clickable { confirmDelete = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete listing", tint = Danger)
                }
            } else {
                PrimaryButton("Message seller", onMessage, Modifier.fillMaxWidth())
            }
        }
    }

    if (showReport) {
        ReportDialog(
            onDismiss = { showReport = false },
            onSubmit = { showReport = false; onReport(it) }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete listing", color = Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Keep it") }
            },
            title = { Text("Delete this listing?") },
            text = { Text("It will be removed for everyone. This can't be undone.") },
            containerColor = Surface2
        )
    }
}
