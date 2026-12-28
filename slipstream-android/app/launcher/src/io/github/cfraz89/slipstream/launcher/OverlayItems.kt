package io.github.cfraz89.slipstream.launcher

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import io.github.cfraz89.slipstream.CalloutLook
import io.github.cfraz89.slipstream.DrawableImage
import io.github.cfraz89.slipstream.PadCallouts
import io.github.cfraz89.slipstream.PadColors
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlinx.coroutines.delay

/** Of a row's height. */
internal const val ROW_PADDING = 0.2f
internal const val ROW_ICON = 0.6f
/** A notification's picture. */
private const val PICTURE = 0.75f

/** Off the highlighted row's end. */
private val INSET = 10.dp
/** Between segments, as Material's lists have. */
private val SEGMENT_GAP = 2.dp
private val SEGMENT_CORNER = 6.dp
private val GROUP_CORNER = 24.dp
private val BUBBLE = 16.dp
/** Three rows of labels, with the lines under the last. */
private val PAD_HEIGHT = 132.dp
private const val MESSAGES = 6
private const val AGE_REFRESH_MS = 30_000L

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS

/** Above an item, for one that isn't first. */
internal fun ItemLook.gap(row: Dp) = when (this) {
    is ItemLook.GroupAction -> SEGMENT_GAP
    ItemLook.ClearAll -> 16.dp
    is ItemLook.App, is ItemLook.Group, is ItemLook.Media, is ItemLook.Mode -> row / 10
}

/** The highlight, for whatever it's on. */
private class Highlight(val fill: Color, val content: Color)

@Composable
private fun highlight(on: Boolean, plain: Color = Palette.card): Highlight {
    val fill by animateColorAsState(if (on) Palette.accent else plain, overlayMotion.fastEffectsSpec(), label = "fill")
    val content by animateColorAsState(if (on) Palette.onAccent else Palette.text, overlayMotion.fastEffectsSpec(), label = "content")
    return Highlight(fill, content)
}

@Composable
private fun corner(size: Dp): Dp = animateDpAsState(size, overlayMotion.fastSpatialSpec(), label = "corner").value.coerceAtLeast(0.dp)

/** Grows out from its start as the overlay opens. */
private fun Modifier.enters(entry: Entry) = graphicsLayer {
    alpha = entry.alpha
    scaleX = lerp(0.6f, 1f, entry.progress())
    transformOrigin = TransformOrigin(0f, 0.5f)
}

/** [item], highlighted while [on]; an app's icon is left out while it [flies]. */
@Composable
internal fun ItemView(item: OverlayItem, on: Boolean, row: Dp, entry: Entry, flies: () -> Boolean, onClick: () -> Unit) {
    val modifier = Modifier.semantics { selected = on }
    when (val look = item.look) {
        is ItemLook.App -> AppRow(look, on, row, modifier.enters(entry), flies, onClick)
        is ItemLook.Group -> GroupCard(look, on, row, modifier.enters(entry), onClick)
        is ItemLook.GroupAction -> ActionRow(look, on, row, modifier.enters(entry), onClick)
        ItemLook.ClearAll -> ClearAll(on, modifier.graphicsLayer { alpha = entry.alpha }, onClick)
        is ItemLook.Mode -> ModeCard(look, on, modifier.enters(entry), onClick)
        is ItemLook.Media -> {}
    }
}

@Composable
private fun AppRow(app: ItemLook.App, on: Boolean, row: Dp, modifier: Modifier, flies: () -> Boolean, onClick: () -> Unit) {
    val look = highlight(on)
    val inset by animateDpAsState(if (on) 0.dp else INSET, overlayMotion.fastSpatialSpec(), label = "inset")
    Row(
        modifier.fillMaxWidth().height(row).padding(end = inset.coerceAtLeast(0.dp))
            .tappable(RoundedCornerShape(corner(if (on) row / 2 else row / 4)), onClick = onClick).background(look.fill)
            .padding(horizontal = row * ROW_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DrawableImage(app.icon, Modifier.size(row * ROW_ICON).graphicsLayer { alpha = if (flies()) 0f else 1f })
        Spacer(Modifier.width(row * ROW_PADDING))
        Text(
            app.title, Modifier.weight(1f), style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold, look.content),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (app.current) {
            val open = stringResource(R.string.open)
            Box(Modifier.size(10.dp).background(look.content, CircleShape).semantics { contentDescription = open })
        }
    }
}

/** A notification group; expanded, its messages follow the header the highlight is on. */
@Composable
private fun GroupCard(look: ItemLook.Group, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val group = look.group
    val expanded = look.expanded
    val around = corner(if (on) row / 2 else GROUP_CORNER)
    val bottom = corner(if (expanded) SEGMENT_CORNER else if (on) row / 2 else GROUP_CORNER)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(around, around, bottom, bottom)).background(Palette.card)) {
        val header = highlight(on, Color.Transparent)
        Row(
            Modifier.fillMaxWidth().heightIn(min = row * 1.2f)
                .tappable(RoundedCornerShape(around), onClick = onClick).background(header.fill)
                .padding(horizontal = row * ROW_PADDING, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Picture(group.latest, row * PICTURE)
            Spacer(Modifier.width(row * ROW_PADDING))
            GroupWords(look, row, header.content)
            Column(Modifier.padding(start = 12.dp), Arrangement.spacedBy(4.dp), Alignment.End) {
                Text(age(group.latest.time), style = flatText((row.value * 0.22f).sp, color = header.content.copy(alpha = 0.8f)), maxLines = 1)
                if (group.lines.size > 1) {
                    Text(
                        "${group.lines.size}",
                        Modifier.widthIn(min = 28.dp).background(header.content.copy(alpha = 0.16f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                        style = flatText((row.value * 0.22f).sp, FontWeight.Bold, header.content), textAlign = TextAlign.Center,
                    )
                }
            }
        }
        if (expanded) Messages(group.lines.takeLast(MESSAGES), row, Modifier.padding(start = row * (ROW_PADDING * 2 + PICTURE), end = 14.dp, bottom = 14.dp, top = 4.dp))
    }
}

@Composable
private fun RowScope.GroupWords(look: ItemLook.Group, row: Dp, color: Color) {
    val latest = look.group.lines.last()
    Column(Modifier.weight(1f)) {
        Text(
            look.group.title, style = flatText((row.value * 0.31f).sp, FontWeight.SemiBold, color),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val text = if (look.expanded) look.group.latest.app else latest.said()
        if (text.isNotEmpty()) Text(
            text, style = flatText((row.value * 0.26f).sp, color = color.copy(alpha = 0.85f)),
            maxLines = if (look.expanded) 1 else 2, overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun NoteLine.said() = if (from == null) text else "$from: $text"

/** Bubbles that read as one. */
@Composable
private fun Messages(lines: List<NoteLine>, row: Dp, modifier: Modifier) {
    Column(modifier, Arrangement.spacedBy(SEGMENT_GAP)) {
        lines.forEachIndexed { i, line ->
            val top = if (i == 0) BUBBLE else SEGMENT_CORNER
            val bottom = if (i == lines.lastIndex) BUBBLE else SEGMENT_CORNER
            Text(
                line.said(),
                Modifier.fillMaxWidth().background(Palette.tonal, RoundedCornerShape(top, top, bottom, bottom)).padding(horizontal = 14.dp, vertical = 8.dp),
                style = flatText((row.value * 0.26f).sp, color = Palette.onTonal), maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Who it's from with its app at the corner, else the app. */
@Composable
private fun Picture(note: Note, size: Dp) {
    Box(Modifier.size(size)) {
        if (note.picture == null) {
            DrawableImage(note.icon, Modifier.fillMaxSize())
        } else {
            DrawableImage(note.picture, Modifier.fillMaxSize().clip(CircleShape), crop = true)
            DrawableImage(note.icon, Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(size * 0.45f))
        }
    }
}

@Composable
private fun age(time: Long): String {
    val age by produceState(System.currentTimeMillis() - time, time) {
        while (true) {
            value = System.currentTimeMillis() - time
            delay(AGE_REFRESH_MS)
        }
    }
    return when {
        age < MINUTE_MS -> stringResource(R.string.age_now)
        age < HOUR_MS -> stringResource(R.string.age_minutes, age / MINUTE_MS)
        age < DAY_MS -> stringResource(R.string.age_hours, age / HOUR_MS)
        else -> stringResource(R.string.age_days, age / DAY_MS)
    }
}

/** A segment under its group. */
@Composable
private fun ActionRow(action: ItemLook.GroupAction, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val look = highlight(on)
    val height = row * 0.85f
    val top = corner(if (on) height / 2 else SEGMENT_CORNER)
    val bottom = corner(if (on) height / 2 else if (action.last) GROUP_CORNER else SEGMENT_CORNER)
    Box(
        modifier.fillMaxWidth().height(height).tappable(RoundedCornerShape(top, top, bottom, bottom), onClick = onClick).background(look.fill)
            .padding(start = row * (ROW_PADDING * 2 + PICTURE), end = 18.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            stringResource(action.title, action.app), style = flatText((row.value * 0.29f).sp, FontWeight.SemiBold, look.content),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ClearAll(on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val look = highlight(on, Color.Transparent)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(48.dp).tappable(CircleShape, onClick = onClick).background(look.fill).padding(start = 16.dp, end = 20.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Icon(painterResource(UiR.drawable.ic_sl_close), null, Modifier.size(22.dp), tint = look.content)
            Text(stringResource(R.string.clear_all), style = flatText(18.sp, FontWeight.SemiBold, look.content))
        }
    }
}

/** For a pad on [body]. */
@Composable
internal fun padColors(body: Color = Palette.background) = PadColors(body, Palette.tonal, Palette.text, Palette.accent, Palette.onAccent)

@Composable
private fun ModeCard(look: ItemLook.Mode, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val pad = HomeOverlay.pad ?: return
    val colors = highlight(on)
    val line = if (on) Palette.onAccent else Palette.accent
    val dot = if (on) Palette.text else Palette.accent
    Column(
        modifier.fillMaxWidth().tappable(RoundedCornerShape(corner(if (on) 44.dp else 28.dp)), onClick = onClick).background(colors.fill)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        PadCallouts(
            pad.shape, look.mode.labels, emptySet(),
            CalloutLook(
                padColors(if (on) Palette.onAccent else Palette.background), line.copy(alpha = 0.75f), dot, dot,
                flatText(20.sp, FontWeight.SemiBold, colors.content), flatText(17.sp, color = colors.content.copy(alpha = 0.85f)),
            ),
            Modifier.fillMaxWidth().height(PAD_HEIGHT), scale = 0.6f,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    look.mode.name, Modifier.weight(1f, fill = false).alignByBaseline(),
                    style = flatText(24.sp, FontWeight.Bold, colors.content), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (look.current && pad.modes.size > 1) {
                    Text(
                        stringResource(R.string.mode_in_use), Modifier.alignByBaseline(),
                        style = flatText(16.sp, color = colors.content.copy(alpha = 0.8f)), maxLines = 1,
                    )
                }
            }
        }
        if (look.mode.beside.isNotEmpty()) {
            FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(16.dp), Arrangement.spacedBy(2.dp), maxLines = 2) {
                for (button in look.mode.beside) Beside(button, colors.content.copy(alpha = 0.85f))
            }
        }
    }
}

@Composable
private fun Beside(button: OverlayButton, color: Color) {
    val style = flatText(16.sp, color = color)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (button.icon != null) {
            Icon(painterResource(button.icon), button.title, Modifier.size(20.dp), tint = color)
        } else {
            Text(button.title, style = flatText(16.sp, FontWeight.Bold, color), maxLines = 1)
        }
        Text((listOf(button.label.text) + button.label.more).joinToString(" · "), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
