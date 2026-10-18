package com.campusplug.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
