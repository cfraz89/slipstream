package io.github.cfraz89.slipstream

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.hypot

/** A button's place on a pad, [turn] degrees round from the top; null for the middle. */
enum class PadPlace(val turn: Float?) {
    UP(0f), RIGHT(90f), DOWN(180f), LEFT(270f), MIDDLE(null);

    companion object {
        /** The middle button's radius, of the ring's. */
        const val MIDDLE_SIZE = 0.44f

        /** The one of [places] at [at] on a ring [size] across; null outside it. */
        fun at(at: Offset, size: Float, places: Set<PadPlace>): PadPlace? {
            val x = at.x - size / 2
            val y = at.y - size / 2
            val out = hypot(x, y) / (size / 2)
            val place = when {
                out > 1f -> return null
                out <= MIDDLE_SIZE -> MIDDLE
                kotlin.math.abs(x) > kotlin.math.abs(y) -> if (x > 0) RIGHT else LEFT
                else -> if (y > 0) DOWN else UP
            }
            return place.takeIf { it in places }
        }
    }
}

/** A device's pad: those of its [places] that are [lit] filled with [accent]. */
@Composable
fun PadRing(places: Set<PadPlace>, lit: Set<PadPlace>, line: Color, accent: Color, onAccent: Color, modifier: Modifier = Modifier) {
    val motion = MotionScheme.expressive()
    val fills = PadPlace.entries.associateWith { place ->
        key(place) {
            val on = place in lit
            val fill by animateFloatAsState(if (on) 1f else 0f, motion.fastSpatialSpec(), label = "lit")
            val glyph by animateColorAsState(if (on) onAccent else line, motion.fastEffectsSpec(), label = "glyph")
            fill to glyph
        }
    }
    Canvas(modifier) {
        val stroke = Stroke(size.minDimension * 0.025f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val ring = size.minDimension / 2 - stroke.width / 2
        val middle = ring * PadPlace.MIDDLE_SIZE
        drawCircle(line.copy(alpha = line.alpha * 0.08f), ring)
        for (place in places) {
            val (fill, glyph) = fills.getValue(place)
            val turn = place.turn
            if (turn == null) {
                drawCircle(accent, middle * fill.coerceAtLeast(0f))
            } else {
                rotate(turn) {
                    segment(accent, ring, middle, fill)
                    chevron(glyph, (ring + middle) / 2, ring * (0.1f + 0.02f * fill), stroke)
                }
            }
        }
        drawCircle(line, ring, style = stroke)
        if (PadPlace.MIDDLE in places) drawCircle(line, middle, style = stroke)
    }
}

/** The ring's top quarter, growing out from its middle by [fill]. */
private fun DrawScope.segment(color: Color, ring: Float, middle: Float, fill: Float) {
    if (fill <= 0f) return
    val gap = ring * 0.07f
    val width = (ring - middle - 2 * gap) * fill
    val radius = (ring + middle) / 2
    drawArc(
        color, -90f - 34f * fill, 68f * fill, false,
        topLeft = Offset(center.x - radius, center.y - radius), size = Size(radius * 2, radius * 2),
        style = Stroke(width.coerceAtLeast(0f), cap = StrokeCap.Butt),
    )
}

private fun DrawScope.chevron(color: Color, radius: Float, half: Float, stroke: Stroke) {
    val at = center.y - radius
    val path = Path().apply {
        moveTo(center.x - half, at + half / 2)
        lineTo(center.x, at - half / 2)
        lineTo(center.x + half, at + half / 2)
    }
    drawPath(path, color, style = Stroke(stroke.width * 1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}
