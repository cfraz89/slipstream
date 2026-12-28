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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** A button's place on a pad. */
enum class PadPlace(val title: String) {
    UP("Up"), RIGHT("Right"), DOWN("Down"), LEFT("Left"), MIDDLE("Middle");

    companion object {
        /** The one of [places] at [at] on a [shape] [size] across; null outside it. */
        fun at(at: Offset, size: Float, shape: PadShape, places: Set<PadPlace>): PadPlace? {
            val x = at.x - size / 2
            val y = at.y - size / 2
            val out = hypot(x, y) / (size / 2)
            val place = when {
                out > 1f -> return null
                out <= shape.middle -> MIDDLE
                abs(x) > abs(y) -> if (x > 0) RIGHT else LEFT
                else -> if (y > 0) DOWN else UP
            }
            return place.takeIf { it in places }
        }
    }
}

/** What's printed on a button. */
internal sealed interface PadMark {
    data object Triangle : PadMark
    data object Chevron : PadMark
    /** The way a dial goes, round it. */
    data object Turn : PadMark
    data class Words(val text: String) : PadMark
    data object Voice : PadMark
}

/**
 * How a pad looks. Lengths are of its radius, and positions from its centre: [hub] is the ring
 * round the [middle] button, and [marked] how far out the other buttons' marks are.
 */
enum class PadShape(
    internal val hub: Float,
    val middle: Float,
    internal val marked: Float,
    internal val marks: Map<PadPlace, PadMark>,
) {
    /** The 1000MT-X's, on its left handlebar. */
    CFMOTO(
        0.39f, 0.32f, 0.68f,
        mapOf(
            PadPlace.UP to PadMark.Triangle, PadPlace.DOWN to PadMark.Triangle,
            PadPlace.LEFT to PadMark.Words("BACK"), PadPlace.RIGHT to PadMark.Words("SET"),
            PadPlace.MIDDLE to PadMark.Voice,
        ),
    ),

    /** Arrows round a button. */
    RING(0.46f, 0.4f, 0.73f, ARROWS),

    /** A dial: its left and right are turns, and its middle a press. */
    KNOB(0.62f, 0.55f, 0.8f, mapOf(PadPlace.LEFT to PadMark.Turn, PadPlace.RIGHT to PadMark.Turn));

    /** What a rider would call [place]. */
    fun title(place: PadPlace) = when {
        this != KNOB -> place.title
        place == PadPlace.MIDDLE -> "Press"
        else -> "Turn ${place.title.lowercase()}"
    }

    internal val outline: Path by lazy {
        when (this) {
            CFMOTO -> rounded(ARM + ARM.mirrored(1, -1).reversed() + ARM.mirrored(-1, -1) + ARM.mirrored(-1, 1).reversed(), 0.057f)
            RING -> circle(1f)
            KNOB -> rounded(
                List(KNURLS * 2) { i ->
                    val turn = PI * i / KNURLS
                    val out = if (i % 2 == 0) 1f else 0.95f
                    Offset(out * sin(turn).toFloat(), -out * cos(turn).toFloat())
                },
                0.01f,
            )
        }
    }

    /** What lights for a button. */
    internal fun key(place: PadPlace): Path = when {
        place == PadPlace.MIDDLE -> circle(middle)
        this == CFMOTO -> rounded(
            when (place) {
                PadPlace.UP -> KEY_UP
                PadPlace.DOWN -> KEY_UP.mirrored(1, -1)
                PadPlace.RIGHT -> KEY_RIGHT
                else -> KEY_RIGHT.mirrored(-1, 1)
            },
            0.057f,
        )
        else -> Path().apply {
            val start = -90f + 90f * place.ordinal - KEY_SWEEP / 2
            arcTo(Rect(Offset.Zero, 0.94f), start, KEY_SWEEP, forceMoveTo = true)
            arcTo(Rect(Offset.Zero, hub), start + KEY_SWEEP, -KEY_SWEEP, forceMoveTo = false)
            close()
        }
    }

    /** Where a callout's line meets a button. */
    internal fun anchor(place: PadPlace): Offset = when (place) {
        PadPlace.MIDDLE -> Offset(-middle, middle) * 0.7f
        PadPlace.LEFT -> Offset(-1f, 0f)
        PadPlace.RIGHT -> Offset(1f, 0f)
        PadPlace.UP -> if (this == CFMOTO) Offset(0.35f, -0.79f) else Offset(0.6f, -0.8f)
        PadPlace.DOWN -> anchor(PadPlace.UP).let { Offset(it.x, -it.y) }
    }
}

private val ARROWS = (PadPlace.entries - PadPlace.MIDDLE).associateWith { PadMark.Chevron }
private const val KNURLS = 90
private const val KEY_SWEEP = 68f

/** The CFMoto pad's outline from the top round to the right, and what lights of its arms. */
private val ARM = listOf(
    Offset(0.236f, -0.953f), Offset(0.368f, -0.83f), Offset(0.387f, -0.566f), Offset(0.566f, -0.387f), Offset(0.858f, -0.255f), Offset(0.981f, -0.132f),
)
private val KEY_UP = listOf(
    Offset(-0.311f, -0.34f), Offset(-0.311f, -0.802f), Offset(-0.208f, -0.887f), Offset(0.208f, -0.887f), Offset(0.311f, -0.802f), Offset(0.311f, -0.34f),
)
private val KEY_RIGHT = listOf(
    Offset(0.34f, -0.302f), Offset(0.821f, -0.189f), Offset(0.915f, -0.094f), Offset(0.915f, 0.094f), Offset(0.821f, 0.189f), Offset(0.34f, 0.302f),
)

private fun List<Offset>.mirrored(x: Int, y: Int) = map { Offset(it.x * x, it.y * y) }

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

private fun circle(radius: Float) = Path().apply { addOval(Rect(Offset.Zero, radius)) }

/** Through [points], its corners cut back by [corner]. */
private fun rounded(points: List<Offset>, corner: Float) = Path().apply {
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

/** [ink] is what's printed on it; a [lit] button's is [onLit]. */
data class PadColors(val body: Color, val middle: Color, val ink: Color, val lit: Color, val onLit: Color)

/** A device's pad: those of its [places] that are [lit] filled. Too small for its marks, it isn't [marked]. */
@Composable
fun PadPicture(
    shape: PadShape, places: Set<PadPlace>, lit: Set<PadPlace>, colors: PadColors, modifier: Modifier = Modifier, marked: Boolean = true,
) {
    val motion = remember { MotionScheme.expressive() }
    val measurer = rememberTextMeasurer()
    val keys = remember(shape, places) { places.associateWith(shape::key) }
    val looks = PadPlace.entries.associateWith { place ->
        key(place) {
            val on = place in lit
            val fill by animateFloatAsState(if (on) 1f else 0f, motion.fastEffectsSpec(), label = "lit")
            val ink by animateColorAsState(if (on) colors.onLit else colors.ink, motion.fastEffectsSpec(), label = "ink")
            fill to ink
        }
    }
    Canvas(modifier) {
        val radius = size.minDimension / 2
        withTransform({
            translate(center.x, center.y)
            scale(radius, radius, Offset.Zero)
        }) {
            drawPath(shape.outline, colors.body)
            for ((place, key) in keys) if (place != PadPlace.MIDDLE) drawPath(key, colors.lit, alpha = looks.getValue(place).first.coerceIn(0f, 1f))
            drawCircle(colors.body, shape.hub, Offset.Zero)
            if (marked) drawCircle(colors.ink, shape.hub, Offset.Zero, alpha = 0.16f, style = Stroke(0.019f))
            if (PadPlace.MIDDLE in places) {
                drawCircle(colors.middle, shape.middle, Offset.Zero)
                drawCircle(colors.lit, shape.middle, Offset.Zero, alpha = looks.getValue(PadPlace.MIDDLE).first.coerceIn(0f, 1f))
            }
        }
        if (marked) for (place in places) {
            shape.marks[place]?.let { mark(it, place, shape.marked * radius, radius, looks.getValue(place).second, measurer) }
        }
    }
}

/** [place] of a pad alone, for beside text: lit on the pad, or the way a dial turns. */
@Composable
fun PlacePicture(shape: PadShape, places: Set<PadPlace>, place: PadPlace, colors: PadColors, modifier: Modifier = Modifier) {
    if (shape == PadShape.KNOB && place != PadPlace.MIDDLE) {
        val arrow = remember { turnArrow(0.62f, from = -270f, sweep = 270f, head = 0.27f) }
        Canvas(modifier) { turn(arrow, place, size.minDimension / 2, colors.lit, 0.17f) }
    } else {
        PadPicture(shape, places, setOf(place), colors, modifier, marked = false)
    }
}

/** [arrow] goes right, so it's mirrored for the left. */
private fun DrawScope.turn(arrow: Path, place: PadPlace, radius: Float, color: Color, width: Float) = withTransform({
    translate(center.x, center.y)
    scale(if (place == PadPlace.LEFT) -radius else radius, radius, Offset.Zero)
}) { drawPath(arrow, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }

private fun DrawScope.mark(mark: PadMark, place: PadPlace, out: Float, radius: Float, color: Color, measurer: TextMeasurer) {
    val at = center + when (place) {
        PadPlace.UP -> Offset(0f, -out)
        PadPlace.RIGHT -> Offset(out, 0f)
        PadPlace.DOWN -> Offset(0f, out)
        PadPlace.LEFT -> Offset(-out, 0f)
        PadPlace.MIDDLE -> Offset.Zero
    }
    when (mark) {
        is PadMark.Words -> {
            val style = TextStyle(color, (radius * 0.14f).toSp(), FontWeight.Bold)
            val words = measurer.measure(mark.text, style, softWrap = false)
            drawText(words, color, at - Offset(words.size.width / 2f, words.size.height / 2f))
        }
        PadMark.Turn -> turn(turnArrow(out / radius, from = -22f, sweep = 42f, head = 0.09f), place, radius, color, 0.05f)
        PadMark.Triangle, PadMark.Chevron -> withTransform({
            translate(at.x, at.y)
            rotate(90f * place.ordinal, Offset.Zero)
            scale(radius, radius, Offset.Zero)
        }) {
            val solid = mark == PadMark.Triangle
            val arrow = Path().apply {
                moveTo(-0.094f, if (solid) 0.075f else 0.05f)
                lineTo(0f, if (solid) -0.075f else -0.05f)
                lineTo(0.094f, if (solid) 0.075f else 0.05f)
                if (solid) close()
            }
            if (solid) drawPath(arrow, color) else drawPath(arrow, color, style = Stroke(0.045f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        PadMark.Voice -> withTransform({
            translate(at.x, at.y)
            scale(radius, radius, Offset.Zero)
        }) {
            drawPath(VOICE_FACE, color)
            drawPath(VOICE_WAVES, color, style = Stroke(0.032f, cap = StrokeCap.Round))
        }
    }
}
