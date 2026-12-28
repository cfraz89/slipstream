package io.github.cfraz89.slipstream

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** What a button does, and [more] for its other presses, e.g. "Hold: Overlay". */
data class PadLabel(val text: String, val more: List<String> = emptyList())

/** [line] joins a button to its label, and [overPad] is that line where it crosses the pad. */
data class CalloutLook(val pad: PadColors, val line: Color, val overPad: Color, val dot: Color, val text: TextStyle, val more: TextStyle)

/** The labels' rows: the title's side holds left and the middle, the other up, right and down. */
private val PadPlace.side get() = if (this == PadPlace.LEFT || this == PadPlace.MIDDLE) -1 else 1

/**
 * Where it all goes in [width] by [height] px, with [above] over the top line for its label and [below] under the bottom ones.
 * The pad is [scale] of the largest that fits.
 */
private class CalloutPlan(private val shape: PadShape, val width: Float, val height: Float, above: Float, below: Float, scale: Float) {
    private val high = above
    private val low = height - below
    val centre = Offset(width / 2, height / 2)
    val radius = min(height / 2, width * PAD_WIDTH / 2) * scale

    fun line(place: PadPlace) = when (place) {
        PadPlace.UP -> high
        PadPlace.LEFT, PadPlace.RIGHT -> centre.y
        PadPlace.DOWN, PadPlace.MIDDLE -> low
    }

    fun from(place: PadPlace) = centre + shape.anchor(place) * radius

    /** Where the line turns level. */
    fun bend(place: PadPlace) = from(place).let { Offset(it.x + place.side * abs(line(place) - it.y), line(place)) }

    fun end(place: PadPlace) = if (place.side > 0) width else 0f

    /** Room for the label over its line. */
    fun room(place: PadPlace) = abs(end(place) - bend(place).x)

    /** Room under its line: to the pad's middle for those under the pad. */
    fun roomUnder(place: PadPlace) = if (line(place) == low) width / 2 else room(place)

    /** Room for the title, over the left's label. */
    val titleRoom get() = centre.x - radius * TITLE_CLEAR

    private companion object {
        const val PAD_WIDTH = 0.42f
        /** Of the pad's radius, past the top button. */
        const val TITLE_CLEAR = 0.45f
    }
}

/** A pad, [scale] of the largest that fits, with a line from each button to what it does. The [title] takes the corner no button's label does. */
@Composable
fun PadCallouts(
    shape: PadShape,
    labels: Map<PadPlace, PadLabel>,
    lit: Set<PadPlace>,
    look: CalloutLook,
    modifier: Modifier = Modifier,
    scale: Float = 1f,
    onPick: ((PadPlace) -> Unit)? = null,
    title: @Composable () -> Unit = {},
) {
    val density = LocalDensity.current
    fun lines(size: TextUnit, count: Int) = with(density) { size.toPx() * LINE_HEIGHT * count }
    val gap = with(density) { GAP.toPx() }
    val touch = if (onPick == null) 0f else with(density) { TOUCH.toPx() }
    val above = maxOf(lines(look.text.fontSize, 1) + gap, touch)
    val below = lines(look.more.fontSize, listOf(PadPlace.MIDDLE, PadPlace.DOWN).maxOf { labels[it]?.more?.size ?: 0 }) + gap
    val pick by rememberUpdatedState(onPick)
    val places = labels.keys
    fun plan(width: Float, height: Float) = CalloutPlan(shape, width, height, above, below, scale)
    Layout(
        contents = listOf<@Composable () -> Unit>(
            { Box { title() } },
            {
                PadPicture(
                    shape, places, lit, look.pad,
                    if (onPick == null) Modifier else Modifier.pointerInput(shape, places) {
                        detectTapGestures { tap -> PadPlace.at(tap, size.width.toFloat(), shape, places)?.let { pick?.invoke(it) } }
                    },
                )
            },
            { for ((place, label) in labels) CalloutLabel(place, shape.title(place), label, place in lit, look, onPick) },
            { for ((place, label) in labels) More(place, label, look) },
        ),
        modifier = modifier.drawBehind {
            val plan = plan(size.width, size.height)
            for (place in places) if (place != PadPlace.MIDDLE) leader(plan, place, look.line)
        }.drawWithContent {
            drawContent()
            val plan = plan(size.width, size.height)
            if (PadPlace.MIDDLE in places) overPad(plan, look)
            for (place in places) dot(plan.from(place), look)
        },
    ) { (titles, pictures, mains, mores), constraints ->
        val plan = plan(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        fun Measurable.within(room: Float) = measure(Constraints(maxWidth = (room - gap).roundToInt().coerceAtLeast(0)))
        val across = (plan.radius * 2).roundToInt()
        val picture = pictures.single().measure(Constraints.fixed(across, across))
        val heading = titles.single().within(plan.titleRoom)
        val texts = places.zip(mains.map { it }).map { (place, text) -> place to text.within(plan.room(place)) }
        val extras = places.zip(mores.map { it }).map { (place, text) -> place to text.within(plan.roomUnder(place)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            heading.place(0, 0)
            picture.place((plan.centre.x - plan.radius).roundToInt(), (plan.centre.y - plan.radius).roundToInt())
            for ((place, text) in texts) text.place(if (place.side > 0) constraints.maxWidth - text.width else 0, (plan.line(place) - text.height).roundToInt())
            for ((place, text) in extras) text.place(if (place.side > 0) constraints.maxWidth - text.width else 0, plan.line(place).roundToInt())
        }
    }
}

private val GAP = 4.dp
private val TOUCH = 48.dp
private const val LINE_HEIGHT = 1.35f
/** The middle's line leaves the pad here, of its radius from the centre along each axis. */
private const val EDGE = 0.47f

private fun DrawScope.leader(plan: CalloutPlan, place: PadPlace, color: Color, from: Offset = plan.from(place)) {
    val bend = plan.bend(place)
    drawLine(color, from, bend, LINE.toPx(), StrokeCap.Round)
    drawLine(color, bend, Offset(plan.end(place), bend.y), LINE.toPx(), StrokeCap.Round)
}

private fun DrawScope.overPad(plan: CalloutPlan, look: CalloutLook) {
    val edge = plan.centre + Offset(-EDGE, EDGE) * plan.radius
    drawLine(look.overPad, plan.from(PadPlace.MIDDLE), edge, LINE.toPx(), StrokeCap.Round)
    leader(plan, PadPlace.MIDDLE, look.line, edge)
}

private fun DrawScope.dot(at: Offset, look: CalloutLook) {
    drawCircle(look.pad.body, DOT.toPx() + LINE.toPx(), at)
    drawCircle(look.dot, DOT.toPx(), at)
}

private val LINE = 1.5.dp
private val DOT = 4.dp

@Composable
private fun CalloutLabel(place: PadPlace, title: String, label: PadLabel, lit: Boolean, look: CalloutLook, onPick: ((PadPlace) -> Unit)?) {
    val color by animateColorAsState(
        if (lit) look.dot else look.text.color, MaterialTheme.motionScheme.fastEffectsSpec(), label = "label",
    )
    val described = Modifier.semantics { contentDescription = (listOf("$title: ${label.text}") + label.more).joinToString() }
    Box(
        if (onPick == null) described else described.clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).clickable { onPick(place) }.heightIn(min = TOUCH),
        contentAlignment = if (place.side > 0) Alignment.BottomEnd else Alignment.BottomStart,
    ) {
        Text(
            label.text, style = look.text, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = if (place.side > 0) TextAlign.End else TextAlign.Start,
        )
    }
}

@Composable
private fun More(place: PadPlace, label: PadLabel, look: CalloutLook) {
    // Read out with the label.
    Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = if (place.side > 0) Alignment.End else Alignment.Start) {
        for (text in label.more) Text(text, style = look.more, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
