package io.github.bakeron.tapedo.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/*
 * Marks drawn by hand instead of the ▸ ↗ ✓ characters: none of the app's fonts has them, so the phone drew
 * them in its own font, in another weight and height (text audit 29.11.2026). Each is sized to the text
 * style it stands next to, so it grows with the text size setting.
 */

@Composable
private fun em(style: TextStyle): Dp =
    with(LocalDensity.current) { (if (style.fontSize.isSpecified) style.fontSize else 14.sp).toDp() }

@Composable
private fun ink(style: TextStyle, color: Color): Color =
    color.takeOrElse { style.color }.takeOrElse { LocalContentColor.current }

/** ▸ - a small filled triangle pointing right, in a square box so it can be turned around its middle. */
@Composable
fun TriangleMark(style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val fill = ink(style, color)
    Canvas(modifier.size(em(style) * 0.75f)) {
        val s = size.width
        val path = Path().apply {
            moveTo(s * 0.28f, s * 0.22f)
            lineTo(s * 0.78f, s * 0.5f)
            lineTo(s * 0.28f, s * 0.78f)
            close()
        }
        drawPath(path, fill)
    }
}

/** ✓ - a tick, drawn like the pen ticks on the cards. */
@Composable
fun TickMark(style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val line = ink(style, color)
    Canvas(modifier.size(em(style) * 0.8f)) {
        val s = size.width
        val stroke = s * 0.14f
        val path = Path().apply {
            moveTo(s * 0.14f, s * 0.54f)
            lineTo(s * 0.4f, s * 0.8f)
            lineTo(s * 0.88f, s * 0.24f)
        }
        drawPath(path, line, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** ↗ - an arrow out of the app, after a key that opens a web page. */
@Composable
fun OutArrowMark(style: TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val line = ink(style, color)
    Canvas(modifier.size(em(style) * 0.7f)) {
        val s = size.width
        val stroke = s * 0.13f
        val path = Path().apply {
            moveTo(s * 0.18f, s * 0.82f)
            lineTo(s * 0.8f, s * 0.2f)
            moveTo(s * 0.36f, s * 0.2f)
            lineTo(s * 0.8f, s * 0.2f)
            lineTo(s * 0.8f, s * 0.64f)
        }
        drawPath(path, line, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
