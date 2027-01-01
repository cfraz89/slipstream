package io.github.cfraz89.slipstream

import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A key off the pad, printed with [mark], and what it does. */
data class SideKey(@StringRes val title: Int, val mark: Mark, val label: PadLabel, val lit: Boolean, val touch: ButtonTouch<Unit>?)

/** In pairs, those that skip together; one left over has a row alone. */
fun keyRows(keys: List<SideKey>): List<List<SideKey>> {
    val (skips, rest) = keys.partition { it.mark is Mark.Skip }
    return rest.chunked(2) + skips.chunked(2)
}

private val KEY_WIDTH = 60.dp
private val KEY_HEIGHT = 44.dp
private val KEY_GAP = 4.dp
private val ROW_HEIGHT = 56.dp
/** From a key's side to where its line starts. */
private val ANCHOR = 10.dp
/** Of the height. */
private const val CORNER = 0.32f
private const val RIM = 0.08f
private const val MARK = 1.15f

/** [keys] in a block under a pad's [PadCallouts], with lines out to their labels. */
@Composable
fun KeyCallouts(keys: List<SideKey>, look: CalloutLook, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        for (row in keyRows(keys)) {
            Row(
                Modifier.heightIn(min = ROW_HEIGHT).height(IntrinsicSize.Min),
                Arrangement.spacedBy(KEY_GAP), Alignment.CenterVertically,
            ) {
                val left = row.first()
                val right = row.getOrNull(1)
                Label(left, Callout.Side.LEFT, look)
                Key(left, Callout.Side.LEFT, look, wide = right == null)
                if (right == null) {
                    Spacer(Modifier.weight(1f))
                } else {
                    Key(right, Callout.Side.RIGHT, look, wide = false)
                    Label(right, Callout.Side.RIGHT, look)
                }
            }
        }
    }
}

@Composable
private fun Key(key: SideKey, side: Callout.Side, look: CalloutLook, wide: Boolean) {
    // Its label is what's read out.
    val tap = if (key.touch == null) Modifier else Modifier.clearAndSetSemantics {}.touches(key.touch, Unit)
    KeyPicture(
        key.mark, key.lit, look.pad,
        Modifier.size(if (wide) KEY_WIDTH * 2 + KEY_GAP else KEY_WIDTH, KEY_HEIGHT).clip(RoundedCornerShape(KEY_HEIGHT * CORNER)).then(tap)
            .drawWithContent {
                drawContent()
                val left = side == Callout.Side.LEFT
                val at = Offset(if (left) ANCHOR.toPx() else size.width - ANCHOR.toPx(), center.y)
                drawLine(look.overPad, Offset(if (left) 0f else size.width, center.y), at, LINE.toPx())
                dot(at, look)
            },
    )
}

@Composable
private fun RowScope.Label(key: SideKey, side: Callout.Side, look: CalloutLook) {
    val left = side == Callout.Side.LEFT
    val color by animateColorAsState(
        if (key.lit) look.dot else look.text.color, remember { MotionScheme.expressive() }.fastEffectsSpec(), label = "label",
    )
    val tap = if (key.touch == null) Modifier else Modifier.clip(RoundedCornerShape(12.dp)).touches(key.touch, Unit)
    val description = key.label.described(stringResource(key.title))
    Column(
        Modifier.weight(1f).fillMaxHeight()
            .semantics(mergeDescendants = true) { contentDescription = description }
            .drawBehind {
                // Over the gap to the key.
                val end = KEY_GAP.toPx()
                drawLine(
                    look.line, Offset(if (left) 0f else -end, center.y), Offset(if (left) size.width + end else size.width, center.y),
                    LINE.toPx(), StrokeCap.Round,
                )
            }
            .then(tap),
    ) {
        Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 3.dp), if (left) Alignment.BottomStart else Alignment.BottomEnd) {
            Text(
                key.label.text.text(), style = look.text, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis,
                textAlign = if (left) TextAlign.Start else TextAlign.End,
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 2.dp), if (left) Alignment.TopStart else Alignment.TopEnd) { More(side, key.label, look) }
    }
}

/** A key printed with [mark], in the pad's materials. */
@Composable
fun KeyPicture(mark: Mark, lit: Boolean, colors: PadColors, modifier: Modifier = Modifier) {
    val motion = remember { MotionScheme.expressive() }
    val measurer = rememberTextMeasurer()
    val fill by animateFloatAsState(if (lit) 1f else 0f, motion.fastEffectsSpec(), label = "lit")
    val ink by animateColorAsState(if (lit) colors.onLit else colors.ink, motion.fastEffectsSpec(), label = "ink")
    Canvas(modifier) {
        val high = size.height
        val rim = high * RIM
        val face = Size(size.width - rim * 2, high - rim * 2)
        val corner = CornerRadius(high * CORNER - rim)
        drawRoundRect(colors.body, cornerRadius = CornerRadius(high * CORNER))
        drawRoundRect(colors.middle, Offset(rim, rim), face, corner)
        drawRoundRect(colors.lit, Offset(rim, rim), face, corner, alpha = fill.coerceIn(0f, 1f))
        drawRoundRect(colors.ink, Offset(rim, rim), face, corner, alpha = 0.16f, style = Stroke(high * 0.02f))
        mark(mark, high * MARK, ink, measurer)
    }
}
