package com.campusplug.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Four dots in a 2x2 grid, the menu icon in the top-left of the reference. */
@Composable
fun DotGridIcon(modifier: Modifier = Modifier, color: Color = TextPrimary, iconSize: Dp = 18.dp) {
    Canvas(modifier.size(iconSize)) {
        val r = size.width * 0.15f
        val a = size.width * 0.28f
        val b = size.width * 0.72f
        drawCircle(color, r, Offset(a, a))
        drawCircle(color, r, Offset(b, a))
        drawCircle(color, r, Offset(a, b))
        drawCircle(color, r, Offset(b, b))
    }
}

/** Two sliders, the filter icon at the right of the search bar. */
@Composable
fun FilterIcon(modifier: Modifier = Modifier, color: Color = TextPrimary, iconSize: Dp = 18.dp) {
    Canvas(modifier.size(iconSize)) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        drawLine(color, Offset(0f, h * 0.3f), Offset(w, h * 0.3f), strokeWidth = stroke)
        drawLine(color, Offset(0f, h * 0.7f), Offset(w, h * 0.7f), strokeWidth = stroke)
        drawCircle(color, w * 0.15f, Offset(w * 0.68f, h * 0.3f))
        drawCircle(color, w * 0.15f, Offset(w * 0.32f, h * 0.7f))
    }
}

/** Grid of squares with a plus in one corner: the first icon in the bottom bar (post an item). */
@Composable
fun SellGridIcon(modifier: Modifier = Modifier, color: Color = TextSecondary, iconSize: Dp = 22.dp) {
    Canvas(modifier.size(iconSize)) {
        val w = size.width
        val gap = w * 0.14f
        val s = (w - gap) / 2f
        val corner = CornerRadius(s * 0.25f, s * 0.25f)
        val sw = w * 0.09f
        val st = Stroke(width = sw)
        drawRoundRect(color, Offset(0f, 0f), Size(s, s), corner, style = st)
        drawRoundRect(color, Offset(0f, s + gap), Size(s, s), corner, style = st)
        drawRoundRect(color, Offset(s + gap, s + gap), Size(s, s), corner, style = st)
        val cx = s + gap + s / 2f
        val cy = s / 2f
        val arm = s * 0.42f
        drawLine(color, Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = sw)
        drawLine(color, Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = sw)
    }
}

enum class NavIcon { Home, Heart, Chat, Person, Bell, Search }

/** Line icons drawn by hand: outlined when idle, filled when selected. Bell and Search are always outlined. */
@Composable
fun NavGlyph(kind: NavIcon, color: Color, filled: Boolean, iconSize: Dp = 24.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(iconSize)) {
        val w = size.width
        val h = size.height
        val line = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val style: DrawStyle = if (filled) Fill else line
        when (kind) {
            NavIcon.Home -> {
                val p = Path().apply {
                    moveTo(w * 0.50f, h * 0.12f)
                    lineTo(w * 0.90f, h * 0.46f)
                    lineTo(w * 0.80f, h * 0.46f)
                    lineTo(w * 0.80f, h * 0.86f)
                    lineTo(w * 0.20f, h * 0.86f)
                    lineTo(w * 0.20f, h * 0.46f)
                    lineTo(w * 0.10f, h * 0.46f)
                    close()
                }
                drawPath(p, color, style = style)
            }
            NavIcon.Heart -> {
                val p = Path().apply {
                    moveTo(w * 0.50f, h * 0.86f)
                    cubicTo(w * 0.05f, h * 0.55f, w * 0.10f, h * 0.15f, w * 0.34f, h * 0.15f)
                    cubicTo(w * 0.44f, h * 0.15f, w * 0.50f, h * 0.22f, w * 0.50f, h * 0.30f)
                    cubicTo(w * 0.50f, h * 0.22f, w * 0.56f, h * 0.15f, w * 0.66f, h * 0.15f)
                    cubicTo(w * 0.90f, h * 0.15f, w * 0.95f, h * 0.55f, w * 0.50f, h * 0.86f)
                    close()
                }
                drawPath(p, color, style = style)
            }
            NavIcon.Chat -> {
                val p = Path().apply {
                    addRoundRect(RoundRect(w * 0.10f, h * 0.14f, w * 0.90f, h * 0.72f, w * 0.18f, w * 0.18f))
                    moveTo(w * 0.28f, h * 0.68f)
                    lineTo(w * 0.24f, h * 0.90f)
                    lineTo(w * 0.48f, h * 0.70f)
                    close()
                }
                drawPath(p, color, style = style)
            }
            NavIcon.Person -> {
                drawCircle(color, w * 0.20f, Offset(w * 0.50f, h * 0.30f), style = style)
                val p = Path().apply {
                    moveTo(w * 0.15f, h * 0.88f)
                    cubicTo(w * 0.15f, h * 0.56f, w * 0.85f, h * 0.56f, w * 0.85f, h * 0.88f)
                    close()
                }
                drawPath(p, color, style = style)
            }
            NavIcon.Bell -> {
                val body = Path().apply {
                    moveTo(w * 0.18f, h * 0.74f)
                    lineTo(w * 0.82f, h * 0.74f)
                    lineTo(w * 0.74f, h * 0.62f)
                    lineTo(w * 0.74f, h * 0.44f)
                    cubicTo(w * 0.74f, h * 0.20f, w * 0.26f, h * 0.20f, w * 0.26f, h * 0.44f)
                    lineTo(w * 0.26f, h * 0.62f)
                    close()
                }
                drawPath(body, color, style = line)
                val clapper = Path().apply {
                    moveTo(w * 0.40f, h * 0.82f)
                    cubicTo(w * 0.42f, h * 0.94f, w * 0.58f, h * 0.94f, w * 0.60f, h * 0.82f)
                }
                drawPath(clapper, color, style = line)
            }
            NavIcon.Search -> {
                drawCircle(color, w * 0.28f, Offset(w * 0.44f, h * 0.44f), style = line)
                drawLine(color, Offset(w * 0.65f, h * 0.65f), Offset(w * 0.88f, h * 0.88f), strokeWidth = w * 0.085f, cap = StrokeCap.Round)
            }
        }
    }
}
