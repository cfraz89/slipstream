package io.github.cfraz89.slipstream

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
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

/** What a button does, and [more] for its other presses, e.g. "Hold: Open/hide dash". */
data class PadLabel(val text: Wording, val more: List<Wording> = emptyList()) {
    /** All on one line. */
    val line: Wording get() = Wording.Joined(listOf(text) + more, " · ")

    /** Read out for the button called [title]. */
    @Composable
    fun described(title: String): String = "$title: ${Wording.Joined(listOf(text) + more, ", ").text()}"
}

/** [line] joins a button to its label, and [overPad] is that line where it crosses the pad. */
data class CalloutLook(val pad: PadColors, val line: Color, val overPad: Color, val dot: Color, val text: TextStyle, val more: TextStyle)

/**
 * Where an [illustration] and its labels go in [width] by [height] px, with [above] over the top line for its label and
 * [below] under the bottom ones. The illustration is [scale] of the largest that fits.
 */
private class CalloutPlan(
    private val illustration: Illustration,
    val width: Float,
    val height: Float,
    above: Float,
    below: Float,
    scale: Float,
    showLabels: Boolean,
) {
    private val high = above
    private val low = height - below
    val centre = Offset(width / 2, height / 2)
    private val padWidth = if (showLabels) width * LABELLED_PAD_WIDTH else width
    val radius = min(height, padWidth) / 2 * scale

    fun line(callout: Callout) = when (callout.row) {
        Callout.Row.TOP -> high
        Callout.Row.MIDDLE -> centre.y
        Callout.Row.BOTTOM -> low
    }

    fun from(callout: Callout) = centre + callout.anchor * radius

    fun outline() = illustration.body.path().apply {
        transform(Matrix().apply {
            translate(centre.x, centre.y)
            scale(radius, radius)
        })
    }

    /** Where the line turns level. */
    fun bend(callout: Callout) = from(callout).let {
        val along = abs(line(callout) - it.y)
        Offset(if (callout.side == Callout.Side.RIGHT) it.x + along else it.x - along, line(callout))
    }

    fun end(callout: Callout) = if (callout.side == Callout.Side.RIGHT) width else 0f

    /** Room for the label over its line. */
    fun room(callout: Callout) = abs(end(callout) - bend(callout).x)

    /** Room under its line: to the middle for those under the illustration. */
    fun roomUnder(callout: Callout) = if (callout.row == Callout.Row.BOTTOM) width / 2 else room(callout)

    /** Room for the title, over the left's label. */
    val titleRoom get() = centre.x - radius * TITLE_CLEAR

    private companion object {
        const val LABELLED_PAD_WIDTH = 0.42f
        /** Of the radius, past the top button. */
        const val TITLE_CLEAR = 0.45f
    }
}

/**
 * An [illustration], [scale] of the largest that fits, with a line from each button to what it does. The [title] takes
 * the top left, where no button's label goes.
 */
@Composable
fun PadCallouts(
    illustration: Illustration,
    labels: Map<PadPlace, PadLabel>,
    lit: Set<PadPlace>,
    look: CalloutLook,
    modifier: Modifier = Modifier,
    scale: Float = 1f,
    touch: ButtonTouch<PadPlace>? = null,
    showLabels: Boolean = true,
    title:@Composable () -> Unit = {},
) {
    val density = LocalDensity.current
    fun lines(size: TextUnit, count: Int) = with(density) { size.toPx() * LINE_HEIGHT * count }
    val gap = with(density) { GAP.toPx() }
    val touched = if (touch == null) 0f else with(density) { TOUCH.toPx() }
    val places = labels.keys
    val visibleLabels = if (showLabels) labels else emptyMap()
    val callouts = visibleLabels.keys.map { illustration.parts.getValue(it).callout }
    val above = maxOf(lines(look.text.fontSize, 1) + gap, touched)
    val below = lines(
        look.more.fontSize,
        visibleLabels.values.zip(callouts).maxOfOrNull { (label, callout) -> if (callout.row == Callout.Row.BOTTOM) label.more.size else 0 } ?: 0,
    ) + gap
    fun plan(width: Float, height: Float) = CalloutPlan(illustration, width, height, above, below, scale, showLabels)
    Layout(
        contents = listOf<@Composable () -> Unit>(
            { Box { title() } },
            {
                PadPicture(
                    illustration, places, lit, look.pad,
                    Modifier.touchesAt(touch) { at, size ->
                        val radius = size.width / 2f
                        illustration.placeAt((at - Offset(radius, radius)) / radius, places)
                    },
                )
            },
            { for ((place, label) in visibleLabels) CalloutLabel(place, illustration.parts.getValue(place), label, place in lit, look, touch) },
            { for ((place, label) in visibleLabels) More(illustration.parts.getValue(place).callout.side, label, look) },
        ),
        modifier = modifier.drawBehind {
            val plan = plan(size.width, size.height)
            for (callout in callouts) leader(plan, callout, look.line)
        }.drawWithContent {
            drawContent()
            val plan = plan(size.width, size.height)
            clipPath(plan.outline()) { for (callout in callouts) leader(plan, callout, look.overPad) }
            for (callout in callouts) dot(plan.from(callout), look, min(DOT.toPx(), plan.radius * DOT_SHARE))
        },
    ) { (titles, pictures, mains, mores), constraints ->
        val plan = plan(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        fun Measurable.within(room: Float) = measure(Constraints(maxWidth = (room - gap).roundToInt().coerceAtLeast(0)))
        val across = (plan.radius * 2).roundToInt()
        val picture = pictures.single().measure(Constraints.fixed(across, across))
        val heading = titles.single().within(plan.titleRoom)
        val texts = callouts.zip(mains.map { it }).map { (callout, text) -> callout to text.within(plan.room(callout)) }
        val extras = callouts.zip(mores.map { it }).map { (callout, text) -> callout to text.within(plan.roomUnder(callout)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            fun left(callout: Callout, width: Int) = if (callout.side == Callout.Side.RIGHT) constraints.maxWidth - width else 0
            heading.place(0, 0)
            picture.place((plan.centre.x - plan.radius).roundToInt(), (plan.centre.y - plan.radius).roundToInt())
            for ((callout, text) in texts) text.place(left(callout, text.width), (plan.line(callout) - text.height).roundToInt())
            for ((callout, text) in extras) text.place(left(callout, text.width), plan.line(callout).roundToInt())
        }
    }
}

private val GAP = 4.dp
private val TOUCH = 48.dp
private const val LINE_HEIGHT = 1.35f

private fun DrawScope.leader(plan: CalloutPlan, callout: Callout, color: Color) {
    val bend = plan.bend(callout)
    drawLine(color, plan.from(callout), bend, LINE.toPx(), StrokeCap.Round)
    drawLine(color, bend, Offset(plan.end(callout), bend.y), LINE.toPx(), StrokeCap.Round)
}

internal fun DrawScope.dot(at: Offset, look: CalloutLook, radius: Float = DOT.toPx()) {
    drawCircle(look.pad.body, radius * (1 + LINE / DOT), at)
    drawCircle(look.dot, radius, at)
}

internal val LINE = 1.5.dp
private val DOT = 4.dp
/** Of a small pad's radius, clear of its marks. */
private const val DOT_SHARE = 0.05f

@Composable
private fun CalloutLabel(place: PadPlace, part: Part, label: PadLabel, lit: Boolean, look: CalloutLook, touch: ButtonTouch<PadPlace>?) {
    val color by animateColorAsState(
        if (lit) look.dot else look.text.color, MaterialTheme.motionScheme.fastEffectsSpec(), label = "label",
    )
    val right = part.callout.side == Callout.Side.RIGHT
    val description = label.described(stringResource(part.title))
    val described = Modifier.semantics { contentDescription = description }
    Box(
        if (touch == null) described
        else described.clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).touches(touch, place).heightIn(min = TOUCH),
        contentAlignment = if (right) Alignment.BottomEnd else Alignment.BottomStart,
    ) {
        Text(
            label.text.text(), style = look.text, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = if (right) TextAlign.End else TextAlign.Start,
        )
    }
}

@Composable
internal fun More(side: Callout.Side, label: PadLabel, look: CalloutLook) {
    // Read out with the label.
    Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = if (side == Callout.Side.RIGHT) Alignment.End else Alignment.Start) {
        for (more in label.more) Text(more.text(), style = look.more, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
