package io.github.cfraz89.slipstream.launcher

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalSlider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.DrawableImage
import io.github.cfraz89.slipstream.scaleMultiplier
import io.github.cfraz89.slipstream.text
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlin.math.roundToInt

/** Of a row's height. */
private const val ICON = 0.42f
/** An arrow or sign. */
private const val MARK = 0.36f
private const val PICTURE = 0.6f
/** With a value under its title. */
private const val PICTURE_ROW = 1.2f
private const val LETTERS = 0.5f
private const val SCALE_CARD = 3.4f

private val SCALE_TRACK = 56.dp
private val SCALE_TRACK_CORNER = 16.dp
private val SCALE_THUMB = DpSize(72.dp, 4.dp)

/** Its setting's row, with the value in use, pictured. */
@Composable
internal fun SettingRow(look: ItemLook.Setting, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val title = stringResource(look.setting.title)
    val colors = highlight(on)
    val pad = HomeDash.pad
    val scale = HomeDash.scale
    val settings = HomeDash.settings
    @Composable
    fun Pictured(value: String, picture: @Composable (Modifier) -> Unit) =
        PictureRow(title, value, colors, row, modifier, onClick, picture) { Chevron(colors, row) }
    when (look.setting) {
        QuickSetting.SOUND -> settings?.sound?.let { sound ->
            Pictured(sound.title(sound.output).text()) { IconPicture(sound.icon(sound.output), colors.content, row, it) }
        }
        QuickSetting.MAPPING -> if (pad != null) Pictured(pad.inUse.text()) { IconPicture(pad.current.icon,colors.content, row, it) }
        QuickSetting.SCALE -> if (scale != null) {
            val value = scale.label().let { if (scale.percent == scale.default) stringResource(R.string.default_value, it) else it }
            Pictured(value) { ScaleLetters(scale, colors.content, row * LETTERS, it) }
        }
        QuickSetting.THEME -> if (settings != null) Pictured(stringResource(settings.theme.title)) { ThemeSwatch(settings.theme, colors.content, it) }
        QuickSetting.DISCONNECT -> DisconnectButton(title, look.setting.icon, destructive(on), row, modifier, onClick)
    }
}

@Composable
private fun DisconnectButton(title: String, icon: Int, colors: Highlight, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.fillMaxWidth(), Alignment.Center) {
        Row(
            Modifier.height(row).tappable(CircleShape, onClick = onClick).background(colors.fill).padding(start = row * 0.35f, end = row * 0.45f),
            Arrangement.spacedBy(row * ROW_PADDING / 2), Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), null, Modifier.size(row * ICON), tint = colors.content)
            Text(title, style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold, colors.content), maxLines = 1)
        }
    }
}

@Composable
private fun Chevron(colors: Highlight, row: Dp) =
    Icon(painterResource(UiR.drawable.ic_sl_chevron), null, Modifier.size(row * MARK), tint = colors.content.copy(alpha = 0.85f))

@Composable
internal fun ChoiceRow(look: ItemLook.Choice, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val colors = if (look.destructive) destructive(on) else highlight(on)
    Row(
        modifier.fillMaxWidth().height(row).tappable(RoundedCornerShape(ITEM_CORNER), onClick = onClick).background(colors.fill)
            .padding(horizontal = row * ROW_PADDING),
        Arrangement.spacedBy(row * ROW_PADDING), Alignment.CenterVertically,
    ) {
        Icon(painterResource(look.icon), null, Modifier.size(row * ICON), tint = colors.content)
        Text(
            stringResource(look.title), Modifier.weight(1f),
            style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold, colors.content), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** [value] is under the title. */
@Composable
private fun PictureRow(
    title: String, value: String?, colors: Highlight, row: Dp, modifier: Modifier, onClick: () -> Unit,
    picture: @Composable (Modifier) -> Unit, end: @Composable () -> Unit,
) {
    // Centred where a ChoiceRow's icon is, and the titles in line.
    val beside = row * (ROW_PADDING - (PICTURE - ICON) / 2)
    Row(
        modifier.fillMaxWidth().height(if (value == null) row else row * PICTURE_ROW)
            .tappable(RoundedCornerShape(ITEM_CORNER), onClick = onClick).background(colors.fill).padding(start = beside, end = row * ROW_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture(Modifier.padding(end = beside).size(row * PICTURE))
        Column(Modifier.weight(1f).padding(end = row * ROW_PADDING)) {
            Text(
                title, style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold, colors.content),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (value != null) Text(
                value, style = flatText((row.value * 0.28f).sp, color = colors.content.copy(alpha = 0.85f)),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        end()
    }
}

@Composable
internal fun HeadingText(heading: Heading, row: Dp, modifier: Modifier) = Row(
    modifier.padding(start = row * ROW_PADDING, bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
) {
    heading.icon?.let { DrawableImage(it, Modifier.size(row * MARK)) }
    Text(
        heading.title.text(), style = flatText((row.value * 0.26f).sp, FontWeight.SemiBold, Palette.textSecondary),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun PageTitle(setting: QuickSetting, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val name = stringResource(setting.title)
    val app = HomeDash.front?.takeIf { setting.ofApp }
    Row(
        modifier.height((row * 0.75f).coerceAtLeast(48.dp)).tappable(CircleShape, onClick = onClick).padding(start = 8.dp, end = 20.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(painterResource(UiR.drawable.ic_sl_arrow_back), stringResource(R.string.back), Modifier.size(row * MARK), tint = Palette.text)
        Text(
            app?.let { stringResource(R.string.setting_app, name, it.label) } ?: name,
            style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ThemeCard(look: ItemLook.ThemeChoice, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val colors = highlight(on)
    PictureRow(stringResource(look.theme.title), null, colors, row, modifier, onClick, { ThemeSwatch(look.theme, colors.content, it) }) {
        if (look.current) InUse(on, colors, row)
    }
}

@Composable
internal fun IconCard(title: String, icon: Int, current: Boolean, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val colors = highlight(on)
    PictureRow(title, null, colors, row, modifier, onClick, { IconPicture(icon, colors.content, row, it) }) {
        if (current) InUse(on, colors, row)
    }
}

@Composable
private fun InUse(on: Boolean, colors: Highlight, row: Dp) = Icon(
    painterResource(UiR.drawable.ic_sl_check), stringResource(R.string.mode_in_use), Modifier.size(row * ICON),
    tint = if (on) colors.content else Palette.accent,
)

@Composable
private fun IconPicture(icon: Int, color: Color, row: Dp, modifier: Modifier) = Box(modifier, Alignment.Center) {
    Icon(painterResource(icon), null, Modifier.size(row * ICON), tint = color)
}

private val upperLeft = GenericShape { size, _ ->
    lineTo(size.width, 0f)
    lineTo(0f, size.height)
    close()
}

/** Its background and accent, System's half of each, edged in [edge]. */
@Composable
fun ThemeSwatch(theme: Theme, edge: Color, modifier: Modifier) {
    Box(modifier.clip(CircleShape).border(1.5.dp, edge.copy(alpha = 0.4f), CircleShape)) {
        if (theme != Theme.LIGHT) CompositionLocalProvider(LocalDark provides true) { Disc(Modifier.fillMaxSize()) }
        if (theme != Theme.DARK) CompositionLocalProvider(LocalDark provides false) {
            Disc(if (theme == Theme.SYSTEM) Modifier.fillMaxSize().clip(upperLeft) else Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Disc(modifier: Modifier) {
    val (background, accent) = Palette.background to Palette.accent
    Canvas(modifier) {
        drawCircle(background)
        drawCircle(accent, size.minDimension * 0.25f)
    }
}

/** A letter at 1×, dimmed, beside one at the [scale]: the larger is [largest]. */
@Composable
private fun ScaleLetters(scale: DashScale, color: Color, largest: Dp, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(scale.percent / 100f, dashMotion.defaultSpatialSpec(), label = "scale")
    // A spring may overshoot the smallest.
    val times = shown.coerceAtLeast(0.1f)
    Box(modifier, Alignment.Center) {
        Row(
            Modifier.wrapContentSize(unbounded = true).clearAndSetSemantics {},
            Arrangement.spacedBy(largest * 0.08f),
        ) {
            for ((size, alpha) in listOf(1f to 0.45f, times to 1f)) Text(
                "A", Modifier.alignByBaseline(),
                style = flatText((largest.value * size / maxOf(1f, times)).sp, FontWeight.SemiBold, color.copy(alpha = alpha)), maxLines = 1,
            )
        }
    }
}

@Composable
private fun DashScale.label() = "${scaleMultiplier(percent)}×"

/** A bar the device's buttons move, or touch by it or its [steps]: larger, then smaller. */
@Composable
internal fun ScaleCard(steps: List<DashItem>, row: Dp, modifier: Modifier, onTouch: (DashItem) -> Unit) {
    val scale = HomeDash.scale ?: return
    Row(
        modifier.fillMaxWidth().height(row * SCALE_CARD).clip(RoundedCornerShape(ITEM_CORNER)).background(Palette.card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            ScaleLetters(scale, Palette.text, row, Modifier.height(row * 1.4f))
            Text(scale.label(), style = flatText((row.value * 0.5f).sp, FontWeight.SemiBold), maxLines = 1)
            Text(
                stringResource(R.string.scale_default, scaleMultiplier(scale.default)),
                style = flatText((row.value * 0.26f).sp, color = Palette.textSecondary), maxLines = 1,
            )
        }
        ScaleBar(scale, Modifier.fillMaxHeight().width(SCALE_THUMB.width))
        Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
            for (step in steps) {
                val larger = (step.look as ItemLook.Step).larger
                val can = scale.stepped(if (larger) 1 else -1) != scale.percent
                Box(
                    Modifier.size((row * 0.9f).coerceAtLeast(48.dp)).graphicsLayer { alpha = if (can) 1f else 0.38f }
                        .tappable(CircleShape) { onTouch(step) }.background(Palette.tonal),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (larger) UiR.drawable.ic_sl_add else UiR.drawable.ic_sl_remove),
                        stringResource(if (larger) R.string.scale_larger else R.string.scale_smaller), Modifier.size(row * MARK),
                        tint = Palette.onTonal,
                    )
                }
            }
        }
    }
}

@Composable
private fun ScaleBar(scale: DashScale, modifier: Modifier) {
    val (range, step) = scale.range to scale.step
    val percent = scale.percent.toFloat()
    val state = remember(range, step) {
        SliderState(percent, (range.last - range.first) / step - 1, range.first.toFloat()..range.last.toFloat()).apply { shouldAutoSnap = false }
    }
    LaunchedEffect(state, percent) {
        animate(state.value, percent, animationSpec = dashMotion.fastSpatialSpec()) { value, _ -> state.value = value }
    }
    val interaction = remember { MutableInteractionSource() }
    val colors = SliderDefaults.colors(
        thumbColor = Palette.accent, activeTrackColor = Palette.accent, activeTickColor = Palette.onAccent,
        inactiveTrackColor = Palette.tonal, inactiveTickColor = Palette.onTonal,
    )
    val name = stringResource(R.string.scale)
    VerticalSlider(
        state,
        onValueChange = { to -> HomeDash.changeScale { (to / step).roundToInt() * step } },
        modifier.semantics { contentDescription = name },
        topToBottom = false,
        colors = colors,
        interactionSource = interaction,
        thumb = { SliderDefaults.Thumb(interaction, isVertical = true, colors = colors, thumbSize = SCALE_THUMB) },
        track = { SliderDefaults.Track(it, SCALE_TRACK_CORNER, Modifier.width(SCALE_TRACK), colors = colors) },
    )
}
