package com.campusplug.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Palette: deep navy base, one blue for actions, one amber reserved for prices.
val Background = Color(0xFF0C1626)
val Surface1 = Color(0xFF13233B)
val Surface2 = Color(0xFF1B2E4B)
val CardBackground = Surface1
val Purple = Color(0xFF4F8CFF)
val PurpleLight = Color(0xFF8DB4FF)
val Amber = Color(0xFFFFB627)
val AmberInk = Color(0xFF231A00)
val TextPrimary = Color(0xFFF2F6FC)
val TextSecondary = Color(0xFF9FB0C8)
val Border = Color(0xFF2A4064)
val GlassBorder = Color.White.copy(alpha = 0.08f)
val Danger = Color(0xFFFF6B6B)

@Composable
fun CampusPlugTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Purple,
            onPrimary = Color.White,
            background = Background,
            onBackground = TextPrimary,
            surface = Surface1,
            onSurface = TextPrimary,
            surfaceVariant = Surface2,
            onSurfaceVariant = TextSecondary,
            outline = Border,
            error = Danger
        ),
        content = content
    )
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Purple,
    unfocusedBorderColor = Border,
    focusedContainerColor = Surface1,
    unfocusedContainerColor = Surface1,
    focusedLabelColor = PurpleLight,
    unfocusedLabelColor = TextSecondary,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = PurpleLight,
    focusedPlaceholderColor = TextSecondary,
    unfocusedPlaceholderColor = TextSecondary,
    focusedLeadingIconColor = PurpleLight,
    unfocusedLeadingIconColor = TextSecondary,
    focusedTrailingIconColor = PurpleLight,
    unfocusedTrailingIconColor = TextSecondary
)

// ---------- Category tiles: flat colour + emoji, like stickers on a noticeboard ----------

class CategoryStyle(val emoji: String, val color: Color)

private val STYLES = mapOf(
    "Electronics" to CategoryStyle("💻", Color(0xFF2F5BD6)),
    "Phones" to CategoryStyle("📱", Color(0xFF0E8A9E)),
    "Clothes & Shoes" to CategoryStyle("👟", Color(0xFFC2417F)),
    "Books & Notes" to CategoryStyle("📚", Color(0xFF8A5A2B)),
    "Gaming" to CategoryStyle("🎮", Color(0xFF6D45C9)),
    "Furniture" to CategoryStyle("🛋️", Color(0xFF2E8B63)),
    "Food" to CategoryStyle("🍲", Color(0xFFD9622B)),
    "Services" to CategoryStyle("🛠️", Color(0xFF3B6FA0)),
    "Accommodation" to CategoryStyle("🏠", Color(0xFF7A5BB5)),
    "Other" to CategoryStyle("📦", Color(0xFF56657E))
)

fun categoryStyle(category: String): CategoryStyle {
    val c = category.trim()
    STYLES[c]?.let { return it }
    if (c.isNotEmpty()) {
        STYLES.entries
            .firstOrNull { it.key.contains(c, ignoreCase = true) || c.contains(it.key, ignoreCase = true) }
            ?.let { return it.value }
    }
    return STYLES.getValue("Other")
}

@Composable
fun HeroTile(category: String, modifier: Modifier = Modifier, emojiSize: TextUnit = 44.sp) {
    val s = categoryStyle(category)
    Box(modifier.background(s.color), contentAlignment = Alignment.Center) {
        Text(s.emoji, fontSize = emojiSize)
    }
}

// The one memorable element: prices are amber stickers.
@Composable
fun PriceSticker(price: Double, modifier: Modifier = Modifier, big: Boolean = false) {
    Text(
        text = formatPrice(price),
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Amber)
            .padding(horizontal = if (big) 14.dp else 9.dp, vertical = if (big) 7.dp else 4.dp),
        color = AmberInk,
        fontWeight = FontWeight.ExtraBold,
        fontSize = if (big) 22.sp else 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

private val AVATAR_COLORS = listOf(
    Color(0xFF2F5BD6), Color(0xFF0E8A9E), Color(0xFFC2417F),
    Color(0xFF6D45C9), Color(0xFF2E8B63), Color(0xFFD9622B)
)

@Composable
fun Avatar(name: String, size: Dp = 44.dp) {
    val initials = name.trim().split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifBlank { "?" }
    val color = AVATAR_COLORS[(name.hashCode() and 0x7fffffff) % AVATAR_COLORS.size]
    Box(
        Modifier.size(size).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center
    ) {
        Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.38f).sp)
    }
}

@Composable
fun LogoMark(size: Dp = 56.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Purple),
        contentAlignment = Alignment.Center
    ) {
        Text("CP", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.36f).sp)
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) Purple else Surface2)
            .clickable(enabled = enabled && !loading, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
        } else {
            Text(
                text,
                color = if (enabled) Color.White else TextSecondary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .clip(shape)
            .background(if (selected) Purple.copy(alpha = 0.2f) else Surface1)
            .border(1.dp, if (selected) Purple else GlassBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            label,
            color = if (selected) PurpleLight else TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
fun LoadingScreen() {
    Surface(modifier = Modifier.fillMaxSize(), color = Background) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            LogoMark(64.dp)
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(Modifier.size(22.dp), color = PurpleLight, strokeWidth = 2.dp)
        }
    }
}

fun formatPrice(p: Double): String = "KSh " + "%,.0f".format(p)

fun firstName(n: String?): String = n?.trim()?.split(" ")?.firstOrNull { it.isNotBlank() } ?: ""

fun timeAgo(ms: Long): String {
    if (ms <= 0L) return ""
    val m = (System.currentTimeMillis() - ms) / 60000
    return when {
        m < 1 -> "Just now"
        m < 60 -> "${m}m ago"
        m < 1440 -> "${m / 60}h ago"
        m < 10080 -> "${m / 1440}d ago"
        else -> "${m / 10080}w ago"
    }
}
