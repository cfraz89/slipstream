package io.github.cfraz89.slipstream.launcher

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.text.TextStyle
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
import io.github.cfraz89.slipstream.KeyPicture
import io.github.cfraz89.slipstream.PadCallouts
import io.github.cfraz89.slipstream.PadColors
import io.github.cfraz89.slipstream.PadPicture
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlinx.coroutines.delay

/** Of a row's height. */
internal const val ROW_PADDING = 0.2f
internal const val ROW_ICON = 0.6f
/** A notification's picture. */
private const val PICTURE = 0.75f
private const val SETTING_ICON = 0.42f
/** A tick, arrow or sign. */
private const val SETTING_MARK = 0.36f
/** A setting's title's room, of its value's. */
private const val TITLE_SHARE = 1.35f

internal val ITEM_CORNER = 20.dp
/** Between segments, as Material's lists have. */
private val SEGMENT_GAP = 2.dp
private val SEGMENT_CORNER = 6.dp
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
    is ItemLook.GroupAction, is ItemLook.Choice -> SEGMENT_GAP
    ItemLook.ClearAll -> 16.dp
    is ItemLook.App, is ItemLook.Group, is ItemLook.Media, is ItemLook.Mode, is ItemLook.Setting, is ItemLook.Scale,
    is ItemLook.Step, is ItemLook.PageTitle -> row / 10
}

/** The highlight, for whatever it's on. */
internal class Highlight(val fill: Color, val content: Color)

@Composable
internal fun highlight(on: Boolean, plain: Color = Palette.card, plainContent: Color = Palette.text): Highlight {
    val fill by animateColorAsState(if (on) Palette.accent else plain, dashMotion.fastEffectsSpec(), label = "fill")
    val content by animateColorAsState(if (on) Palette.onAccent else plainContent, dashMotion.fastEffectsSpec(), label = "content")
    return Highlight(fill, content)
}

/** Grows out from its start as the dash opens. */
private fun Modifier.enters(entry: Entry) = graphicsLayer {
    alpha = entry.alpha
    scaleX = lerp(0.6f, 1f, entry.progress())
    transformOrigin = TransformOrigin(0f, 0.5f)
}

/** [item], highlighted while [on]; an app's icon is left out while it [flies]. */
@Composable
internal fun ItemView(item: DashItem, on: Boolean, row: Dp, entry: Entry, flies: () -> Boolean, onTouch: (DashItem) -> Unit) {
    val modifier = Modifier.semantics { selected = on }
    val onClick = { onTouch(item) }
    when (val look = item.look) {
        is ItemLook.App -> AppRow(look, on, row, modifier.enters(entry), flies, onClick)
        is ItemLook.Group -> GroupCard(look, on, row, modifier.enters(entry), onClick)
        is ItemLook.GroupAction -> Segment(
            stringResource(look.title, look.app), look.last, on, row, row * (ROW_PADDING * 2 + PICTURE), modifier.enters(entry), onClick,
        )
        ItemLook.ClearAll -> ClearAll(on, modifier.graphicsLayer { alpha = entry.alpha }, onClick)
        is ItemLook.Mode -> ModeCard(look, on, modifier.enters(entry), onClick)
        is ItemLook.Setting -> SettingRow(look, on, row, modifier.enters(entry), onClick)
        is ItemLook.Scale -> ScaleRow(look, item.inside, on, row, modifier.enters(entry), onClick, onTouch)
        is ItemLook.Choice -> Segment(
            stringResource(look.title), look.last, on, row, row * (ROW_PADDING * 2 + SETTING_ICON), modifier.enters(entry), onClick, look.current,
        )
        is ItemLook.PageTitle -> PageTitle(look, row, modifier.graphicsLayer { alpha = entry.alpha }, onClick)
        is ItemLook.Media, is ItemLook.Step -> {}
    }
}

@Composable
private fun AppRow(app: ItemLook.App, on: Boolean, row: Dp, modifier: Modifier, flies: () -> Boolean, onClick: () -> Unit) {
    val look = highlight(on)
    Row(
        modifier.fillMaxWidth().height(row).tappable(RoundedCornerShape(ITEM_CORNER), onClick = onClick).background(look.fill)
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
    val end by animateDpAsState(if (expanded) SEGMENT_CORNER else ITEM_CORNER, dashMotion.fastSpatialSpec(), label = "corner")
    val bottom = end.coerceAtLeast(0.dp)
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(ITEM_CORNER, ITEM_CORNER, bottom, bottom)).background(Palette.card)) {
        val header = highlight(on, Color.Transparent)
        Row(
            Modifier.fillMaxWidth().heightIn(min = row * 1.2f)
                .tappable(RoundedCornerShape(ITEM_CORNER), onClick = onClick).background(header.fill)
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

/** Under the item it's of, its [title] [indent]ed to that item's; ticked while [current]. */
@Composable
private fun Segment(
    title: String, last: Boolean, on: Boolean, row: Dp, indent: Dp, modifier: Modifier, onClick: () -> Unit, current: Boolean = false,
) {
    val look = highlight(on)
    val bottom = if (last) ITEM_CORNER else SEGMENT_CORNER
    val shape = RoundedCornerShape(SEGMENT_CORNER, SEGMENT_CORNER, bottom, bottom)
    Row(
        modifier.fillMaxWidth().height(row * 0.85f).tappable(shape, onClick = onClick).background(look.fill)
            .padding(start = indent, end = row * ROW_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title, Modifier.weight(1f), style = flatText((row.value * 0.29f).sp, FontWeight.SemiBold, look.content),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (current) Icon(
            painterResource(UiR.drawable.ic_sl_tick), stringResource(R.string.mode_in_use), Modifier.size(row * SETTING_MARK),
            tint = if (on) look.content else Palette.accent,
        )
    }
}

/** With its value, and an arrow the way its layer opens. */
@Composable
private fun SettingRow(look: ItemLook.Setting, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val setting = look.setting
    val value = when (setting) {
        QuickSetting.MAPPING -> HomeDash.pad?.current?.name
        QuickSetting.THEME -> HomeDash.settings?.let { stringResource(it.theme.title) }
        QuickSetting.SCALE, QuickSetting.DISCONNECT -> null
    }
    val open = look.open && !setting.page
    val end by animateDpAsState(if (open) SEGMENT_CORNER else ITEM_CORNER, dashMotion.fastSpatialSpec(), label = "corner")
    val turn by animateFloatAsState(if (open) 180f else 0f, dashMotion.fastSpatialSpec(), label = "arrow")
    val bottom = end.coerceAtLeast(0.dp)
    val colors = highlight(on)
    SettingFrame(setting, colors, row, modifier.tappable(RoundedCornerShape(ITEM_CORNER, ITEM_CORNER, bottom, bottom), onClick = onClick)) {
        if (value != null) Text(
            value, Modifier.padding(start = 8.dp, end = 4.dp).weight(1f), textAlign = TextAlign.End,
            style = flatText((row.value * 0.28f).sp, color = colors.content.copy(alpha = 0.85f)), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Icon(
            painterResource(if (setting.page) UiR.drawable.ic_sl_chevron else UiR.drawable.ic_sl_expand), null,
            Modifier.size(row * SETTING_MARK).graphicsLayer { rotationZ = turn }, tint = colors.content.copy(alpha = 0.85f),
        )
    }
}

/** [steps]: larger, then smaller. Its buttons are lit while the device's change it. */
@Composable
private fun ScaleRow(
    look: ItemLook.Scale, steps: List<DashItem>, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit, onTouch: (DashItem) -> Unit,
) {
    val colors = highlight(on)
    val scale = look.scale
    SettingFrame(QuickSetting.SCALE, colors, row, modifier.tappable(RoundedCornerShape(ITEM_CORNER), onClick = onClick)) {
        for (step in steps.reversed()) {
            val larger = (step.look as ItemLook.Step).larger
            if (larger) Text(
                "${scale.label}×", Modifier.widthIn(min = row * 0.95f),
                style = flatText((row.value * 0.3f).sp, FontWeight.Bold, colors.content), textAlign = TextAlign.Center, maxLines = 1,
            )
            val can = if (larger) scale.canGrow else scale.canShrink
            val fill by animateColorAsState(
                colors.content.copy(alpha = if (look.open && on) 1f else 0.14f), dashMotion.fastEffectsSpec(), label = "step",
            )
            val tint = if (look.open && on) colors.fill else colors.content
            Box(
                Modifier.size((row * 0.7f).coerceAtLeast(48.dp)).graphicsLayer { alpha = if (can) 1f else 0.38f }
                    .tappable(CircleShape) { onTouch(step) }.background(fill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(if (larger) UiR.drawable.ic_sl_add else UiR.drawable.ic_sl_remove),
                    stringResource(if (larger) R.string.scale_larger else R.string.scale_smaller), Modifier.size(row * SETTING_MARK), tint = tint,
                )
            }
        }
    }
}

@Composable
private fun SettingFrame(setting: QuickSetting, colors: Highlight, row: Dp, modifier: Modifier, end: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().height(row).background(colors.fill).padding(horizontal = row * ROW_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val pad = HomeDash.pad.takeIf { setting == QuickSetting.MAPPING }
        if (pad != null) {
            val shown = padColors(colors.content.copy(alpha = 0.35f)).copy(middle = Color.Transparent, lit = colors.content)
            PadPicture(pad.illustration, pad.current.labels.keys, pad.current.moves, shown, Modifier.size(row * SETTING_ICON), marked = false)
        } else {
            Icon(painterResource(setting.icon), null, Modifier.size(row * SETTING_ICON), tint = colors.content)
        }
        Spacer(Modifier.width(row * ROW_PADDING))
        Text(
            stringResource(setting.title), Modifier.weight(TITLE_SHARE),
            style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold, colors.content), maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        end()
    }
}

@Composable
private fun PageTitle(look: ItemLook.PageTitle, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height((row * 0.75f).coerceAtLeast(48.dp)).tappable(CircleShape, onClick = onClick).padding(start = 8.dp, end = 20.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(painterResource(UiR.drawable.ic_sl_arrow_back), stringResource(R.string.back), Modifier.size(row * SETTING_MARK), tint = Palette.text)
        Text(stringResource(look.setting.title), style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold), maxLines = 1)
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
    val pad = HomeDash.pad ?: return
    val colors = highlight(on)
    val line = if (on) Palette.onAccent else Palette.accent
    val dot = if (on) Palette.text else Palette.accent
    Column(
        modifier.fillMaxWidth().tappable(RoundedCornerShape(ITEM_CORNER), onClick = onClick).background(colors.fill)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        val padColors = padColors(if (on) Palette.onAccent else Palette.background)
        PadCallouts(
            pad.illustration, look.mode.labels, emptySet(),
            CalloutLook(
                padColors, line.copy(alpha = 0.75f), dot, dot,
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
                    val tag = if (on) colors.content else Palette.accent
                    Icon(painterResource(UiR.drawable.ic_sl_tick), null, Modifier.size(20.dp).align(Alignment.CenterVertically), tint = tag)
                    Text(
                        stringResource(R.string.mode_in_use), Modifier.alignByBaseline(),
                        style = flatText(17.sp, FontWeight.SemiBold, tag), maxLines = 1,
                    )
                }
            }
        }
        if (look.mode.beside.isNotEmpty()) {
            FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(16.dp), Arrangement.spacedBy(4.dp), maxLines = 2) {
                for (button in look.mode.beside) Beside(button, padColors, flatText(16.sp, color = colors.content.copy(alpha = 0.85f)))
            }
        }
    }
}

@Composable
internal fun Beside(button: DashButton, key: PadColors, style: TextStyle) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        KeyPicture(button.mark, false, key, Modifier.size(36.dp, 26.dp).semantics { contentDescription = button.title })
        Text(button.label.line, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
