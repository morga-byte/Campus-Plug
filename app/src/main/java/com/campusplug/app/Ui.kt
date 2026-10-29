package com.campusplug.app

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

const val BUILD_LABEL = "UI build 73"

// ---------- Theme: cream and lavender glass, orange accent, with dark mode ----------

object CpDark {
    var enabled by mutableStateOf(false)
}

fun toggleDark(context: Context) {
    CpDark.enabled = !CpDark.enabled
    context.getSharedPreferences("cp", Context.MODE_PRIVATE).edit().putBoolean("dark", CpDark.enabled).apply()
}

private fun pick(light: Long, dark: Long): Color = if (CpDark.enabled) Color(dark) else Color(light)

val Background: Color get() = pick(0xFFFFF8F2, 0xFF140C18)
val BgLavender: Color get() = pick(0xFFFFF8F2, 0xFF1C1319)
val BgTint: Color get() = pick(0xFFFFF8F2, 0xFF1C1319)
val CardBg: Color get() = if (CpDark.enabled) Color(0x17FFFFFF) else Color(0x99FFFFFF)
val GlassEdgeTop: Color get() = if (CpDark.enabled) Color(0x4DFFFFFF) else Color(0xE6FFFFFF)
val GlassEdgeBottom: Color get() = if (CpDark.enabled) Color(0x0FFFFFFF) else Color(0x33FFFFFF)
/** Bright orange for button and Sell-button surfaces. Text on it is dark ink, never white. */
val BrandBright = Brush.verticalGradient(listOf(Color(0xFFFF9A55), Color(0xFFFF6A13)))
val OnBrand = Color(0xFF1D1521)
val Surface1: Color get() = pick(0xFFFFFFFF, 0xFF241A2B)
val Surface2: Color get() = pick(0xFFF6EFEA, 0xFF2F2338)
val CardBackground: Color get() = Surface1
val Purple: Color get() = pick(0xFFC2410C, 0xFFFF8F45)
val Purple2 = Color(0xFFD9480F)
val PurpleLight: Color get() = pick(0xFFC2410C, 0xFFFF8F45)
val Amber = Color(0xFFF59E0B)
val AmberInk = Color(0xFF231A00)
val TextPrimary: Color get() = pick(0xFF1D1521, 0xFFFBF4F0)
val TextSecondary: Color get() = pick(0xFF6B6070, 0xFFC4B8CC)
val Border: Color get() = if (CpDark.enabled) Color(0x29FFFFFF) else Color(0x1A3C1E14)
val GlassBorder: Color get() = Border
val GlassFill: Color get() = CardBg
val Danger = Color(0xFFC81E4B)
val HeartRed = Color(0xFFE11D48)
val ShadowTint: Color get() = if (CpDark.enabled) Color(0x66000000) else Color(0x26783C14)
val BrandBrush = Brush.linearGradient(listOf(Color(0xFFD9480F), Color(0xFFC2410C)))

@Composable
fun CampusPlugTheme(content: @Composable () -> Unit) {
    val dark = CpDark.enabled
    MaterialTheme(
        colorScheme = if (dark) {
            darkColorScheme(
                primary = Purple, onPrimary = Color.White,
                background = Background, onBackground = TextPrimary,
                surface = Surface1, onSurface = TextPrimary,
                surfaceVariant = Surface2, onSurfaceVariant = TextSecondary,
                outline = Border, error = Danger
            )
        } else {
            lightColorScheme(
                primary = Purple, onPrimary = Color.White,
                background = Background, onBackground = TextPrimary,
                surface = Surface1, onSurface = TextPrimary,
                surfaceVariant = Surface2, onSurfaceVariant = TextSecondary,
                outline = Border, error = Danger
            )
        },
        content = content
    )
}

// ---------- Surfaces and motion ----------

/** The white rounded card with a soft warm shadow used everywhere in the design. */
fun Modifier.card(shape: Shape = RoundedCornerShape(22.dp), shadow: Boolean = true): Modifier =
    this
        .then(if (shadow) Modifier.shadow(14.dp, shape, ambientColor = ShadowTint, spotColor = ShadowTint) else Modifier)
        .clip(shape)
        .background(CardBg, shape)
        .border(1.dp, Brush.verticalGradient(listOf(GlassEdgeTop, GlassEdgeBottom)), shape)

fun Modifier.glass(shape: Shape = RoundedCornerShape(20.dp), alpha: Float = 0.62f): Modifier =
    card(shape, shadow = false)

/** Cream page lit by an orange glow top-left, a lavender glow right and a peach glow bottom-left, so glass panels have something to show through. */
fun Modifier.glassBackdrop(): Modifier {
    val base = Background
    val dark = CpDark.enabled
    val orange = if (dark) Color(0xA6FF6A13) else Color(0xFFFFB27A)
    val lav = if (dark) Color(0x807B5CFF) else Color(0xFFD9C7F7)
    val peach = if (dark) Color(0x66FF8F45) else Color(0xFFFFC9A0)
    return this.background(base).drawBehind {
        val w = size.width
        val h = size.height
        fun glow(c: Color, center: Offset, r: Float) = drawCircle(
            brush = Brush.radialGradient(colorStops = arrayOf(0f to c, 1f to Color.Transparent), center = center, radius = r),
            radius = r, center = center
        )
        glow(orange, Offset(w * 0.12f, h * 0.06f), 360.dp.toPx())
        glow(lav, Offset(w * 0.95f, h * 0.32f), 330.dp.toPx())
        glow(peach, Offset(w * 0.15f, h * 0.88f), 360.dp.toPx())
    }
}

fun Modifier.pressScale(onClick: () -> Unit, scaleDown: Float = 0.96f, enabled: Boolean = true): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) scaleDown else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

fun Modifier.dashedBorder(color: Color, radius: Dp, width: Dp = 1.5.dp): Modifier = this.drawBehind {
    drawRoundRect(
        color = color,
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width = width.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f))
    )
}

@Composable
fun Entrance(index: Int, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(index >= 10) }
    LaunchedEffect(Unit) {
        if (!shown) {
            delay(index * 45L)
            shown = true
        }
    }
    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "entrance"
    )
    Box(Modifier.graphicsLayer { alpha = progress; translationY = (1f - progress) * 40f }) { content() }
}

@Composable
fun shimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1200f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerX"
    )
    return Brush.linearGradient(
        listOf(CardBg, BgTint, CardBg),
        start = Offset(x - 400f, 0f),
        end = Offset(x, 240f)
    )
}

@Composable
fun SkeletonTile(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(165.dp).clip(RoundedCornerShape(24.dp)).background(shimmerBrush()))
}

// ---------- Toast ----------

object Toaster {
    var message by mutableStateOf<String?>(null)
    var tick by mutableStateOf(0)
}

fun toast(message: String) {
    Toaster.message = message
    Toaster.tick += 1
}

@Composable
fun ToastHost(modifier: Modifier = Modifier) {
    val msg = Toaster.message
    var last by remember { mutableStateOf("") }
    LaunchedEffect(msg) { if (msg != null) last = msg }
    LaunchedEffect(Toaster.tick) {
        if (Toaster.message != null) {
            delay(2200)
            Toaster.message = null
        }
    }
    AnimatedVisibility(
        visible = msg != null,
        modifier = modifier,
        enter = slideInVertically(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) { -it * 2 } + fadeIn(),
        exit = slideOutVertically { -it * 2 } + fadeOut()
    ) {
        Text(
            msg ?: last,
            color = Background,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            modifier = Modifier.clip(CircleShape).background(TextPrimary).padding(horizontal = 18.dp, vertical = 12.dp)
        )
    }
}

// ---------- Bottom sheet ----------

@Composable
fun SheetHost(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = remember { MutableTransitionState(false).apply { targetState = true } }
    val maxH = (LocalConfiguration.current.screenHeightDp * 0.92f).dp
    val noRipple = remember { MutableInteractionSource() }
    val noRipple2 = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visibleState = state, enter = fadeIn(tween(200))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0x80140A14))
                    .clickable(interactionSource = noRipple, indication = null, onClick = onClose)
            )
        }
        AnimatedVisibility(
            visibleState = state,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(350, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f))) { it }
        ) {
            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxH)
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .background(Background.copy(alpha = 0.92f))
                    .border(1.dp, Brush.verticalGradient(listOf(GlassEdgeTop, GlassEdgeBottom)), RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .clickable(interactionSource = noRipple2, indication = null) {}
                    .verticalScroll(rememberScrollState())
                    .padding(start = 18.dp, end = 18.dp, top = 10.dp)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(bottom = 24.dp)
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 4.dp, bottom = 14.dp)
                        .size(width = 44.dp, height = 5.dp)
                        .clip(CircleShape)
                        .background(Border)
                )
                content()
            }
        }
    }
}

// ---------- Fields and text ----------

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Purple,
    unfocusedBorderColor = Border,
    focusedContainerColor = CardBg,
    unfocusedContainerColor = CardBg,
    focusedLabelColor = PurpleLight,
    unfocusedLabelColor = TextSecondary,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    cursorColor = Purple,
    focusedPlaceholderColor = TextSecondary,
    unfocusedPlaceholderColor = TextSecondary,
    focusedLeadingIconColor = Purple,
    unfocusedLeadingIconColor = TextSecondary,
    focusedTrailingIconColor = Purple,
    unfocusedTrailingIconColor = TextSecondary
)

@Composable
fun Lbl(text: String) {
    Text(
        text,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = TextSecondary
    )
}

@Composable
fun SafeBanner(text: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(22.dp)
    Text(
        "🛡️ $text",
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color(0xFFFF6A13).copy(alpha = 0.18f))
            .border(1.dp, Brush.verticalGradient(listOf(GlassEdgeTop, GlassEdgeBottom)), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        color = TextPrimary,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    )
}

// ---------- Categories ----------

class CategoryStyle(val emoji: String, val c1: Color, val c2: Color) {
    val color: Color get() = c2
    val brush: Brush get() = Brush.linearGradient(listOf(c1, c2))
}

private val ALL_STYLE = CategoryStyle("✨", Color(0xFFFFD9B8), Color(0xFFFFB27A))

private val STYLES = mapOf(
    "Electronics" to CategoryStyle("💻", Color(0xFFC9C7F5), Color(0xFF9EA3F0)),
    "Phones" to CategoryStyle("📱", Color(0xFFBDD9F2), Color(0xFF8CB8E6)),
    "Clothes & Shoes" to CategoryStyle("👟", Color(0xFFF3C5DD), Color(0xFFE59BC0)),
    "Books & Notes" to CategoryStyle("📚", Color(0xFFE8D3BC), Color(0xFFD4B08A)),
    "Gaming" to CategoryStyle("🎮", Color(0xFFD5C4EE), Color(0xFFB79DE0)),
    "Furniture" to CategoryStyle("🛋️", Color(0xFFDDE8BC), Color(0xFFB7CD86)),
    "Food" to CategoryStyle("🍩", Color(0xFFFFE0A3), Color(0xFFFFC468)),
    "Services" to CategoryStyle("🛠️", Color(0xFFBFE8D6), Color(0xFF8DD3B3)),
    "Accommodation" to CategoryStyle("🏠", Color(0xFFCFDDF5), Color(0xFFA3BCEA)),
    "Other" to CategoryStyle("📦", Color(0xFFE6DFD6), Color(0xFFCBBFB1))
)

fun allCategoryStyle(): CategoryStyle = ALL_STYLE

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
    Box(modifier.background(s.brush), contentAlignment = Alignment.Center) {
        Text(s.emoji, fontSize = emojiSize)
    }
}

@Composable
fun PriceSticker(price: Double, modifier: Modifier = Modifier, big: Boolean = false) {
    Text(
        text = formatPrice(price),
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Purple.copy(alpha = 0.12f))
            .padding(horizontal = if (big) 14.dp else 9.dp, vertical = if (big) 7.dp else 4.dp),
        color = Purple,
        fontWeight = FontWeight.ExtraBold,
        fontSize = if (big) 22.sp else 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

// ---------- Avatars, buttons, chips ----------

@Composable
fun Avatar(name: String, size: Dp = 44.dp) {
    val initial = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFFFF8F45), Color(0xFFC084FC)))),
        contentAlignment = Alignment.Center
    ) {
        Text(initial, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.4f).sp)
    }
}

@Composable
fun LogoMark(size: Dp = 56.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(BrandBrush),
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
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .pressScale(onClick, 0.98f, enabled && !loading)
            .then(
                if (enabled) Modifier.shadow(12.dp, shape, ambientColor = Color(0xFFFF6A13).copy(alpha = 0.45f), spotColor = Color(0xFFFF6A13).copy(alpha = 0.45f))
                else Modifier
            )
            .clip(shape)
            .background(
                if (enabled) BrandBright else Brush.linearGradient(listOf(Surface2, Surface2)),
                shape
            )
            .border(1.dp, Brush.verticalGradient(listOf(Color(0xB3FFFFFF), Color(0x1AFFFFFF))), shape),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(22.dp), color = OnBrand, strokeWidth = 2.dp)
        } else {
            Text(
                text,
                color = if (enabled) OnBrand else TextSecondary,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp
            )
        }
    }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = TextPrimary) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .heightIn(min = 54.dp)
            .pressScale(onClick, 0.98f)
            .clip(shape)
            .background(CardBg)
            .border(1.dp, Brush.verticalGradient(listOf(GlassEdgeTop, GlassEdgeBottom)), shape),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
    }
}

@Composable
fun DangerButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, loading: Boolean = false) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .heightIn(min = 54.dp)
            .pressScale(onClick, 0.98f, !loading)
            .clip(shape)
            .background(Danger),
        contentAlignment = Alignment.Center
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
        else Text(text, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
    }
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val bg by animateColorAsState(
        targetValue = if (selected) Color(0xDB1D1521) else CardBg,
        animationSpec = tween(200),
        label = "chipBg"
    )
    Box(
        Modifier
            .pressScale(onClick, 0.94f)
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, Brush.verticalGradient(listOf(GlassEdgeTop, GlassEdgeBottom)), shape)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) Color(0xFFFFF4EA) else TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun EmojiCircle(glyph: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 46.dp) {
    Box(
        modifier
            .size(size)
            .semantics { contentDescription = description }
            .pressScale(onClick, 0.9f)
            .card(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(glyph, fontSize = 19.sp, color = TextPrimary)
    }
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color? = null,
    tint: Color = TextPrimary,
    size: Dp = 46.dp
) {
    val base = modifier.size(size).pressScale(onClick, 0.9f)
    Box(
        if (background == null) base.card(CircleShape) else base.clip(CircleShape).background(background),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(size * 0.45f))
    }
}

@Composable
fun HeartBadge(favorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, size: Dp = 38.dp) {
    val haptic = LocalHapticFeedback.current
    val bounce = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(favorite) {
        if (first) {
            first = false
        } else {
            bounce.animateTo(1.3f, tween(120))
            bounce.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    Box(
        modifier
            .size(size)
            .graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }
            .card(CircleShape, shadow = false)
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onToggle()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            if (favorite) "♥" else "♡",
            fontSize = 18.sp,
            color = if (favorite) HeartRed else TextSecondary
        )
    }
}

@Composable
fun CategoryCircle(emoji: String, label: String, selected: Boolean, c1: Color, c2: Color, onClick: () -> Unit) {
    val scale by animateFloatAsState(if (selected) 1.08f else 1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "catScale")
    val ring by animateColorAsState(if (selected) Purple else Color.Transparent, tween(250), label = "catRing")
    Column(
        Modifier.width(70.dp).pressScale(onClick, 0.92f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(64.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .shadow(10.dp, CircleShape, ambientColor = ShadowTint, spotColor = ShadowTint)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(c1, c2)))
                .border(2.5.dp, ring, CircleShape),
            contentAlignment = Alignment.Center
        ) { Text(emoji, fontSize = 28.sp) }
        Spacer(Modifier.height(7.dp))
        Text(
            label,
            fontSize = 12.5.sp,
            color = if (selected) Purple else TextPrimary,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

/** One row of a list: white card, 22dp corners, content laid out with 12dp gaps. */
@Composable
fun ListRow(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(onClick, 0.98f)
            .card(RoundedCornerShape(22.dp))
            .padding(13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

private val LOADING_TIPS = listOf(
    "Warming up the marketplace...",
    "Finding deals near you...",
    "Dusting off the textbooks...",
    "Rounding up campus sellers...",
    "Almost there..."
)

/** Three dots that hop one after another, instead of a plain spinner. */
@Composable
private fun BouncingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until 3) {
            val lift by t.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(450, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                    initialStartOffset = StartOffset(i * 150)
                ),
                label = "dot" + i
            )
            Box(
                Modifier
                    .size(10.dp)
                    .graphicsLayer {
                        translationY = -10.dp.toPx() * lift
                        alpha = 0.45f + 0.55f * lift
                    }
                    .clip(CircleShape)
                    .background(Purple)
            )
        }
    }
}

@Composable
fun LoadingScreen() {
    val t = rememberInfiniteTransition(label = "boot")
    val breathe by t.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe"
    )
    val halo by t.animateFloat(
        initialValue = 0.15f,
        targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "halo"
    )
    val orbit by t.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing)),
        label = "orbit"
    )
    val spin by t.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing)),
        label = "spin"
    )
    var tip by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1700)
            tip = (tip + 1) % LOADING_TIPS.size
        }
    }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val appear by animateFloatAsState(if (shown) 1f else 0f, tween(500), label = "appear")
    val icons = listOf("\uD83D\uDECD\uFE0F", "\uD83D\uDCDA", "\uD83C\uDFA7", "\uD83D\uDC5F")
    val spots = listOf(Alignment.TopCenter, Alignment.CenterEnd, Alignment.BottomCenter, Alignment.CenterStart)
    Surface(modifier = Modifier.fillMaxSize().glassBackdrop(), color = Color.Transparent) {
        Column(
            Modifier.fillMaxSize().graphicsLayer { alpha = appear },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(230.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(150.dp)
                        .graphicsLayer { scaleX = breathe; scaleY = breathe; alpha = halo }
                        .background(Brush.radialGradient(listOf(Color(0xFFFF8F45), Color.Transparent)), CircleShape)
                )
                // Campus goodies orbiting the logo, kept upright as they travel.
                Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = orbit }) {
                    for (i in icons.indices) {
                        Text(
                            icons[i],
                            fontSize = 26.sp,
                            modifier = Modifier.align(spots[i]).graphicsLayer { rotationZ = -orbit }
                        )
                    }
                }
                // Glowing arc that chases around the logo.
                Box(
                    Modifier
                        .size(104.dp)
                        .graphicsLayer { rotationZ = spin }
                        .drawBehind {
                            drawArc(
                                brush = Brush.sweepGradient(listOf(Color.Transparent, Color(0xFFFF8F45))),
                                startAngle = 0f,
                                sweepAngle = 280f,
                                useCenter = false,
                                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                )
                Box(Modifier.graphicsLayer { scaleX = breathe; scaleY = breathe }) { LogoMark(72.dp) }
            }
            Spacer(Modifier.height(10.dp))
            Text("Campus Plug", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
            Spacer(Modifier.height(6.dp))
            Crossfade(targetState = tip, animationSpec = tween(500), label = "tip") { i ->
                Text(LOADING_TIPS[i], fontSize = 14.sp, color = TextSecondary, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(28.dp))
            BouncingDots()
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

/** Students see a plain message. Only the admin sees technical details and the one-tap index fix. */
@Composable
fun ErrorNote(message: String, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val admin = isAdminUser(com.google.firebase.auth.FirebaseAuth.getInstance().currentUser)
    val url = Regex("https://console\\.firebase\\.google\\.com\\S+").find(message)?.value
    Column(modifier) {
        if (!admin) {
            Text(
                "We couldn't load this right now. Check your connection and try again.",
                color = TextSecondary,
                fontSize = 14.sp
            )
        } else if (url != null) {
            Text("This list needs a one-time database setup.", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                "Tap the button, then press Create in Firebase. It takes about a minute to build.",
                color = TextSecondary,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            PrimaryButton("Set up now", { openLink(context, url) }, Modifier.fillMaxWidth())
        } else {
            Text(message, color = Danger, fontSize = 13.sp)
        }
    }
}
