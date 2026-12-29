package io.github.cfraz89.slipstream

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

internal fun Figure.path(): Path = when (this) {
    is Figure.Circle -> Path().apply { addOval(Rect(Offset.Zero, radius)) }
    is Figure.Sector -> Path().apply {
        val start = middle - sweep / 2
        arcTo(Rect(Offset.Zero, outer), start, sweep, forceMoveTo = true)
        arcTo(Rect(Offset.Zero, inner), start + sweep, -sweep, forceMoveTo = false)
        close()
    }
    is Figure.Polygon -> Path().apply {
        points.forEachIndexed { i, at ->
            fun toward(other: Offset): Offset {
                val away = (other - at).getDistance()
                return lerp(at, other, min(corner, away / 2) / away)
            }
            val from = toward(points[(i + points.size - 1) % points.size])
            val to = toward(points[(i + 1) % points.size])
            if (i == 0) moveTo(from.x, from.y) else lineTo(from.x, from.y)
            quadraticTo(at.x, at.y, to.x, to.y)
        }
        close()
    }
}

/** Clockwise [out] from the centre, over [sweep] degrees [from] one. */
private fun turnArrow(out: Float, from: Float, sweep: Float, head: Float) = Path().apply {
    addArc(Rect(Offset.Zero, out), from, sweep)
    val end = (from + sweep) * PI / 180
    val across = Offset(cos(end).toFloat(), sin(end).toFloat())
    val back = Offset(across.y, -across.x) * head
    val tip = across * out
    val barbs = listOf(tip + back + across * head, tip + back - across * head)
    moveTo(barbs[0].x, barbs[0].y)
    lineTo(tip.x, tip.y)
    lineTo(barbs[1].x, barbs[1].y)
}

private val VOICE_FACE by lazy {
    Path().apply {
        moveTo(-0.17f, 0.123f)
        lineTo(-0.17f, 0.047f)
        cubicTo(-0.208f, 0f, -0.198f, -0.085f, -0.151f, -0.113f)
        cubicTo(-0.094f, -0.151f, -0.038f, -0.132f, -0.028f, -0.075f)
        lineTo(0f, -0.019f)
        lineTo(-0.028f, -0.009f)
        lineTo(-0.028f, 0.038f)
        cubicTo(-0.028f, 0.066f, -0.047f, 0.066f, -0.085f, 0.066f)
        lineTo(-0.085f, 0.123f)
        close()
    }
}
private val VOICE_WAVES by lazy {
    Path().apply {
        moveTo(0.057f, -0.066f)
        quadraticTo(0.094f, 0f, 0.057f, 0.066f)
        moveTo(0.123f, -0.104f)
        quadraticTo(0.179f, 0f, 0.123f, 0.104f)
    }
}

private val BACK_ARROW by lazy {
    Path().apply {
        moveTo(-0.06f, -0.17f)
        lineTo(-0.16f, -0.07f)
        lineTo(-0.06f, 0.03f)
        moveTo(-0.16f, -0.07f)
        lineTo(0.06f, -0.07f)
        cubicTo(0.2f, -0.07f, 0.2f, 0.14f, 0.06f, 0.14f)
        lineTo(-0.07f, 0.14f)
    }
}
private val HOUSE by lazy {
    Path().apply {
        moveTo(-0.17f, -0.01f)
        lineTo(0f, -0.16f)
        lineTo(0.17f, -0.01f)
        moveTo(-0.115f, -0.04f)
        lineTo(-0.115f, 0.14f)
        lineTo(0.115f, 0.14f)
        lineTo(0.115f, -0.04f)
    }
}
private val SKIP by lazy {
    Path().apply {
        for (x in listOf(-0.17f, -0.01f)) {
            moveTo(x, -0.1f)
            lineTo(x + 0.15f, 0f)
            lineTo(x, 0.1f)
            close()
        }
        addRect(Rect(0.15f, -0.1f, 0.185f, 0.1f))
    }
}

/** [ink] is what's printed on it; a [lit] button's is [onLit]. */
data class PadColors(val body: Color, val middle: Color, val ink: Color, val lit: Color, val onLit: Color)

/** How faint the mark is on a button the device can't send. */
private const val ABSENT = 0.35f

/** An [illustration] with those of its [places] that are [lit] shown pressed. Too small for its marks, it isn't [marked]. */
@Composable
fun PadPicture(
    illustration: Illustration, places: Set<PadPlace>, lit: Set<PadPlace>, colors: PadColors, modifier: Modifier = Modifier, marked: Boolean = true,
) {
    val motion = remember { MotionScheme.expressive() }
    val measurer = rememberTextMeasurer()
    val parts = remember(illustration, places) { illustration.parts.filterKeys { it in places } }
    val body = remember(illustration) { illustration.body.path() }
    val areas = remember(parts) { parts.mapValues { it.value.area.path() } }
    val looks = parts.mapValues { (place, part) ->
        key(place) {
            val on = place in lit
            // Turning shows by its mark, where there are marks.
            val fills = part.effect == PressEffect.Light || !marked
            val fill by animateFloatAsState(if (on && fills) 1f else 0f, motion.fastEffectsSpec(), label = "lit")
            val ink by animateColorAsState(if (!on) colors.ink else if (fills) colors.onLit else colors.lit, motion.fastEffectsSpec(), label = "ink")
            fill.coerceIn(0f, 1f) to ink
        }
    }
    val turned by animateFloatAsState(
        parts.filterKeys { it in lit }.values.sumOf { ((it.effect as? PressEffect.Turn)?.degrees ?: 0f).toDouble() }.toFloat(),
        motion.fastSpatialSpec(), label = "turned",
    )
    Canvas(modifier) {
        val radius = size.minDimension / 2
        withTransform({
            translate(center.x, center.y)
            scale(radius, radius, Offset.Zero)
        }) {
            drawPath(body, colors.body)
            for ((place, area) in areas) if (place != PadPlace.MIDDLE) drawPath(area, colors.lit, alpha = looks.getValue(place).first)
            drawCircle(colors.body, illustration.hub, Offset.Zero)
            if (marked) drawCircle(colors.ink, illustration.hub, Offset.Zero, alpha = 0.16f, style = Stroke(0.019f))
            areas[PadPlace.MIDDLE]?.let {
                drawPath(it, colors.middle)
                drawPath(it, colors.lit, alpha = looks.getValue(PadPlace.MIDDLE).first)
            }
        }
        if (marked) withTransform({ rotate(turned) }) {
            for ((place, part) in illustration.parts) {
                val ink = looks[place]?.second ?: colors.ink.copy(alpha = ABSENT)
                part.mark?.let { mark(it, radius, ink, measurer) }
            }
        }
    }
}

/** Upwards, at the top. */
private val GLYPH_ARROW by lazy { Figure.Polygon(listOf(Offset(-0.38f, -0.48f), Offset(0f, -0.98f), Offset(0.38f, -0.48f)), 0.12f).path() }
private const val GLYPH_OUT = 0.7f

/** Cut out of a disc, upwards. */
private val DISC_ARROW = Figure.Polygon(listOf(Offset(-0.32f, -0.46f), Offset(0f, -0.86f), Offset(0.32f, -0.46f)), 0.08f)

/** A mode as an icon: where it [steps], arrows at its [places] round a dot; else a disc with those it [moves] by cut out. */
@Composable
fun ModeGlyph(places: Set<PadPlace>, moves: Set<PadPlace>, steps: Boolean, color: Color, modifier: Modifier = Modifier) {
    val motion = remember { MotionScheme.expressive() }
    val stepping by animateFloatAsState(if (steps) 1f else 0f, motion.fastSpatialSpec(), label = "steps")
    val disc = remember(moves) {
        Path().apply {
            fillType = PathFillType.EvenOdd
            addOval(Rect(Offset.Zero, 1f))
            addOval(Rect(Offset.Zero, 0.27f))
            for (place in moves - PadPlace.MIDDLE) addPath(DISC_ARROW.path().apply { transform(Matrix().apply { rotateZ(place.ordinal * 90f) }) })
        }
    }
    Canvas(modifier) {
        val radius = size.minDimension / 2
        fun shown(scale: Float, draw: DrawScope.() -> Unit) = withTransform({
            translate(center.x, center.y)
            scale(radius * scale, radius * scale, Offset.Zero)
        }, draw)
        if (stepping < 1f) shown(1 - stepping) { drawPath(disc, color) }
        if (stepping > 0f) shown(stepping) {
            drawCircle(color, 0.24f, Offset.Zero)
            for (place in places - PadPlace.MIDDLE) rotate(place.ordinal * 90f, Offset.Zero) { drawPath(GLYPH_ARROW, color) }
        }
    }
}

/** Which of a pad's [places] to press: arrows, or the middle filled, among dots. */
@Composable
fun PlacesGlyph(places: Set<PadPlace>, press: Set<PadPlace>, color: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    val radius = size.minDimension / 2
    withTransform({
        translate(center.x, center.y)
        scale(radius, radius, Offset.Zero)
    }) {
        for (place in places) {
            val at = if (place == PadPlace.MIDDLE) Offset.Zero else Offset(0f, -GLYPH_OUT)
            rotate(place.ordinal * 90f, Offset.Zero) {
                when {
                    place !in press -> drawCircle(color, 0.12f, at, alpha = 0.6f)
                    place == PadPlace.MIDDLE -> drawCircle(color, 0.4f, at)
                    else -> drawPath(GLYPH_ARROW, color)
                }
            }
        }
    }
}

/** [arrow] is drawn clockwise, so it's mirrored for the other way. */
private fun DrawScope.turn(arrow: Path, clockwise: Boolean, radius: Float, color: Color, width: Float) = withTransform({
    translate(center.x, center.y)
    scale(if (clockwise) radius else -radius, radius, Offset.Zero)
}) { drawPath(arrow, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }

internal fun DrawScope.mark(mark: Mark, radius: Float, color: Color, measurer: TextMeasurer) {
    fun middle(scale: Float = 1f, draw: DrawScope.() -> Unit) = withTransform({
        translate(center.x, center.y)
        scale(radius * scale, radius, Offset.Zero)
    }, draw)
    val line = Stroke(0.045f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (mark) {
        is Mark.Words -> {
            val style = TextStyle(color, (radius * 0.14f).toSp(), FontWeight.Bold)
            val words = measurer.measure(mark.text, style, softWrap = false)
            drawText(words, color, center + mark.at * radius - Offset(words.size.width / 2f, words.size.height / 2f))
        }
        is Mark.Turn -> turn(turnArrow(mark.out, from = -22f, sweep = 42f, head = 0.09f), mark.clockwise, radius, color, 0.05f)
        is Mark.Arrow -> withTransform({
            translate(center.x + mark.at.x * radius, center.y + mark.at.y * radius)
            rotate(mark.degrees, Offset.Zero)
            scale(radius, radius, Offset.Zero)
        }) {
            val height = if (mark.solid) 0.075f else 0.05f
            val arrow = Path().apply {
                moveTo(-0.094f, height)
                lineTo(0f, -height)
                lineTo(0.094f, height)
                if (mark.solid) close()
            }
            if (mark.solid) drawPath(arrow, color) else drawPath(arrow, color, style = Stroke(0.045f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Mark.Voice -> middle {
            drawPath(VOICE_FACE, color)
            drawPath(VOICE_WAVES, color, style = Stroke(0.032f, cap = StrokeCap.Round))
        }
        Mark.Back -> middle { drawPath(BACK_ARROW, color, style = line) }
        Mark.Home -> middle { drawPath(HOUSE, color, style = line) }
        is Mark.Skip -> middle(if (mark.forward) 1f else -1f) { drawPath(SKIP, color) }
    }
}
