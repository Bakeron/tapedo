package io.github.bakeron.tapedo.ui.home

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.bakeron.tapedo.ui.theme.TapedoTheme

/**
 * The voice line: a strip of graph paper with a pen (graphite on Paper, an amber trace on Panel) scribbling a zigzag as loud as the voice,
 * newest sample at the red pen tip on the right. Purely decorative for screen readers -
 * the counter and the "listening" text carry the information.
 *
 * @param trace voice levels 0..1 (oldest first) and the samples taken so far - the zigzag direction follows the count,
 *   so the line does not flicker as it scrolls. Read only while drawing: a new sample redraws the strip, nothing else.
 * @param penUp the microphone is closed for a moment: the pen lifts off the paper (a hollow ring above the line)
 */
@Composable
fun Seismograph(trace: () -> Trace, capacity: Int, modifier: Modifier = Modifier, penUp: Boolean = false) {
    val colors = TapedoTheme.colors
    // Paper: graphite on graph paper. Panel: an amber trace on a dark oscilloscope screen.
    val ink = colors.traceInk
    val reduceMotion = TapedoTheme.reduceMotion
    Spacer(
        modifier
            .fillMaxWidth()
            .height(120.dp)
            .clearAndSetSemantics { }
            .drawWithCache {
                // Graph paper: faint grid, the middle line a little stronger. Built once per size and theme, not every tick.
                val step = 12.dp.toPx()
                val grid = Path()
                var y = size.height / 2 % step
                while (y < size.height) {
                    grid.moveTo(0f, y)
                    grid.lineTo(size.width, y)
                    y += step
                }
                var x = 0f
                while (x < size.width) {
                    grid.moveTo(x, 0f)
                    grid.lineTo(x, size.height)
                    x += step
                }
                val gridStroke = Stroke(0.5.dp.toPx())
                val edgeStroke = Stroke(1.dp.toPx())
                val corner = CornerRadius(4.dp.toPx())
                onDrawBehind {
                    drawRoundRect(colors.tracePaper, cornerRadius = corner)
                    drawRoundRect(colors.cardEdge, cornerRadius = corner, style = edgeStroke)
                    drawPath(grid, colors.traceGrid, style = gridStroke)
                    val mid = size.height / 2
                    drawLine(colors.cardEdge, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 1.dp.toPx())

                    val (levels, sampleCount) = trace()
                    if (levels.isEmpty()) return@onDrawBehind
                    val pad = 10.dp.toPx()
                    if (reduceMotion) {
                        // "Reduce motion": nothing scrolls - a level bar on the middle line grows and shrinks in place,
                        // still saying "I hear you" (author 15.11.2026).
                        val barHeight = 24.dp.toPx()
                        val length = levels.last().coerceIn(0f, 1f) * (size.width - pad * 2)
                        drawRect(ink, Offset(pad, mid - barHeight / 2), Size(length, barHeight))
                        if (penUp) {
                            drawCircle(colors.record, radius = 5.dp.toPx(), center = Offset(size.width - pad, pad + 5.dp.toPx()), style = Stroke(2.dp.toPx()))
                        }
                        return@onDrawBehind
                    }
                    val dx = (size.width - pad * 2) / capacity
                    val amp = size.height / 2 - pad
                    val firstIndex = sampleCount - levels.size
                    val path = Path()
                    levels.forEachIndexed { i, level ->
                        // Right-aligned: the newest sample sits at the pen tip.
                        val px = size.width - pad - (levels.size - 1 - i) * dx
                        val sign = if ((firstIndex + i) % 2 == 0L) -1f else 1f
                        val py = mid + sign * level * amp
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    drawPath(path, ink, style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

                    if (penUp) {
                        // Lifted pen: off the trace, near the top edge, hollow - nothing is being written.
                        drawCircle(colors.record, radius = 5.dp.toPx(), center = Offset(size.width - pad, pad + 5.dp.toPx()), style = Stroke(2.dp.toPx()))
                    } else {
                        val tipY = mid + (if ((sampleCount - 1) % 2 == 0L) -1f else 1f) * levels.last() * amp
                        drawCircle(colors.record, radius = 4.dp.toPx(), center = Offset(size.width - pad, tipY))
                    }
                }
            },
    )
}
