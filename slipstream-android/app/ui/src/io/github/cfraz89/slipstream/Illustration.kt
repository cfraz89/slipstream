package io.github.cfraz89.slipstream

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import io.github.cfraz89.slipstream.ui.R
import kotlin.math.PI
import kotlin.math.atan2

/** A button's place on a pad, clockwise from the top. */
enum class PadPlace(@StringRes val title: Int) {
    UP(R.string.up), RIGHT(R.string.right), DOWN(R.string.down), LEFT(R.string.left), MIDDLE(R.string.middle)
}

/** An area of a drawing. */
sealed interface Figure {
    operator fun contains(at: Offset): Boolean

    data class Circle(val radius: Float) : Figure {
        override fun contains(at: Offset) = at.getDistance() <= radius
    }

    /** Corners cut back by [corner]. */
    data class Polygon(val points: List<Offset>, val corner: Float) : Figure {
        override fun contains(at: Offset) = points.indices.count { i ->
            val a = points[i]
            val b = points[(i + 1) % points.size]
            (a.y > at.y) != (b.y > at.y) && at.x < a.x + (at.y - a.y) / (b.y - a.y) * (b.x - a.x)
        } % 2 == 1
    }

    /** Of a ring from [inner] to [outer], [sweep] degrees about [middle], clockwise from the right. */
    data class Sector(val middle: Float, val sweep: Float, val inner: Float, val outer: Float) : Figure {
        override fun contains(at: Offset): Boolean {
            val away = (atan2(at.y, at.x) * 180 / PI.toFloat() - middle).mod(360f)
            return at.getDistance() in inner..outer && minOf(away, 360 - away) <= sweep / 2
        }
    }
}

/** What's printed on a button. */
sealed interface Mark {
    /** Pointing [degrees] clockwise from up; an outline unless [solid]. */
    data class Arrow(val at: Offset, val degrees: Float, val solid: Boolean) : Mark

    data class Words(val at: Offset, val text: String) : Mark

    /** An arrow round the drawing, [out] from its centre, on the side it turns to. */
    data class Turn(val out: Float, val clockwise: Boolean) : Mark

    data object Voice : Mark

    /** An arrow turning back. */
    data object Back : Mark

    data object Home : Mark

    /** To the next track, or the previous. */
    data class Skip(val forward: Boolean) : Mark
}

/** How a press shows. */
sealed interface PressEffect {
    /** Its button fills. */
    data object Light : PressEffect

    /** The drawing's marks go round by [degrees], clockwise, and the button's own lights. */
    data class Turn(val degrees: Float) : PressEffect
}

/** A line from [anchor], on the button, to a label at the [side] and [row]. */
data class Callout(val anchor: Offset, val side: Side, val row: Row) {
    enum class Side { LEFT, RIGHT }
    enum class Row { TOP, MIDDLE, BOTTOM }
}

/** A button: [title] is what a rider would call it, and [area] what's tapped and lit. */
data class Part(@StringRes val title: Int, val area: Figure, val mark: Mark?, val effect: PressEffect, val callout: Callout)

/** How switchgear looks. Lengths are of its radius, and positions from its centre. [hub] is the ring round the middle button. */
sealed class Illustration(val body: Figure, val hub: Float, val parts: Map<PadPlace, Part>) {
    fun title(place: PadPlace) = parts[place]?.title ?: place.title

    /** The one of [places] at [at], or nearest it; null outside the drawing. */
    fun placeAt(at: Offset, places: Set<PadPlace>): PadPlace? {
        if (at.getDistance() > 1f) return null
        val here = parts.filterKeys { it in places }
        return here.entries.firstOrNull { at in it.value.area }?.key
            ?: here.entries.minByOrNull { (at - it.value.callout.anchor).getDistance() }?.key
    }

    /** The 1000MT-X's, on its left handlebar. */
    data object CfmotoPad : Illustration(
        body = Figure.Polygon(CROSS, CORNER),
        hub = 0.39f,
        parts = mapOf(
            PadPlace.UP to Part(
                R.string.up, Figure.Polygon(ARM_UP, CORNER), Mark.Arrow(Offset(0f, -0.68f), 0f, solid = true), PressEffect.Light,
                Callout(Offset(0.21f, -0.7f), Callout.Side.RIGHT, Callout.Row.TOP),
            ),
            PadPlace.RIGHT to Part(
                R.string.right, Figure.Polygon(ARM_RIGHT, CORNER), Mark.Words(Offset(0.66f, 0f), "SET"), PressEffect.Light,
                Callout(Offset(0.91f, 0f), Callout.Side.RIGHT, Callout.Row.MIDDLE),
            ),
            PadPlace.DOWN to Part(
                R.string.down, Figure.Polygon(ARM_UP.mirrored(1, -1), CORNER), Mark.Arrow(Offset(0f, 0.68f), 180f, solid = true), PressEffect.Light,
                Callout(Offset(0.21f, 0.7f), Callout.Side.RIGHT, Callout.Row.BOTTOM),
            ),
            PadPlace.LEFT to Part(
                R.string.left, Figure.Polygon(ARM_RIGHT.mirrored(-1, 1), CORNER), Mark.Words(Offset(-0.66f, 0f), "BACK"), PressEffect.Light,
                Callout(Offset(-0.91f, 0f), Callout.Side.LEFT, Callout.Row.MIDDLE),
            ),
            PadPlace.MIDDLE to middle(R.string.middle,0.32f, Mark.Voice),
        ),
    )

    /** Arrows round a button. */
    data object DPad : Illustration(
        body = Figure.Circle(1f),
        hub = 0.46f,
        parts = mapOf(
            PadPlace.UP to Part(
                R.string.up, quarter(-90f, 0.46f), Mark.Arrow(Offset(0f, -0.73f), 0f, solid = false), PressEffect.Light,
                Callout(Offset(0.34f, -0.76f), Callout.Side.RIGHT, Callout.Row.TOP),
            ),
            PadPlace.RIGHT to Part(
                R.string.right, quarter(0f, 0.46f), Mark.Arrow(Offset(0.73f, 0f), 90f, solid = false), PressEffect.Light,
                Callout(Offset(0.9f, 0f), Callout.Side.RIGHT, Callout.Row.MIDDLE),
            ),
            PadPlace.DOWN to Part(
                R.string.down, quarter(90f, 0.46f), Mark.Arrow(Offset(0f, 0.73f), 180f, solid = false), PressEffect.Light,
                Callout(Offset(0.34f, 0.76f), Callout.Side.RIGHT, Callout.Row.BOTTOM),
            ),
            PadPlace.LEFT to Part(
                R.string.left, quarter(180f, 0.46f), Mark.Arrow(Offset(-0.73f, 0f), 270f, solid = false), PressEffect.Light,
                Callout(Offset(-0.9f, 0f), Callout.Side.LEFT, Callout.Row.MIDDLE),
            ),
            PadPlace.MIDDLE to middle(R.string.middle,0.4f, null),
        ),
    )

    data object Dial : Illustration(
        body = Figure.Circle(1f),
        hub = 0.62f,
        parts = mapOf(
            PadPlace.RIGHT to Part(
                R.string.turn_right, quarter(0f, 0.62f), Mark.Turn(0.8f, clockwise = true), PressEffect.Turn(14f),
                Callout(Offset(0.93f, 0f), Callout.Side.RIGHT, Callout.Row.MIDDLE),
            ),
            PadPlace.LEFT to Part(
                R.string.turn_left, quarter(180f, 0.62f), Mark.Turn(0.8f, clockwise = false), PressEffect.Turn(-14f),
                Callout(Offset(-0.93f, 0f), Callout.Side.LEFT, Callout.Row.MIDDLE),
            ),
            PadPlace.MIDDLE to middle(R.string.press,0.55f, null),
        ),
    )
}

private const val CORNER = 0.057f

/** The CFMoto pad's outline from the top round to the right, then all the way round. */
private val QUADRANT = listOf(
    Offset(0.236f, -0.953f), Offset(0.368f, -0.83f), Offset(0.387f, -0.566f), Offset(0.566f, -0.387f), Offset(0.858f, -0.255f), Offset(0.981f, -0.132f),
)
private val CROSS =
    QUADRANT + QUADRANT.mirrored(1, -1).reversed() + QUADRANT.mirrored(-1, -1) + QUADRANT.mirrored(-1, 1).reversed()
private val ARM_UP = listOf(
    Offset(-0.311f, -0.34f), Offset(-0.311f, -0.802f), Offset(-0.208f, -0.887f), Offset(0.208f, -0.887f), Offset(0.311f, -0.802f), Offset(0.311f, -0.34f),
)
private val ARM_RIGHT = listOf(
    Offset(0.34f, -0.302f), Offset(0.821f, -0.189f), Offset(0.915f, -0.094f), Offset(0.915f, 0.094f), Offset(0.821f, 0.189f), Offset(0.34f, 0.302f),
)

private fun List<Offset>.mirrored(x: Int, y: Int) = map { Offset(it.x * x, it.y * y) }

private fun quarter(middle: Float, hub: Float) = Figure.Sector(middle, 68f, hub, 0.94f)

private fun middle(@StringRes title: Int, radius: Float, mark: Mark?) = Part(
    title, Figure.Circle(radius), mark, PressEffect.Light,
    Callout(Offset(-radius, radius) * 0.7f, Callout.Side.LEFT, Callout.Row.BOTTOM),
)
