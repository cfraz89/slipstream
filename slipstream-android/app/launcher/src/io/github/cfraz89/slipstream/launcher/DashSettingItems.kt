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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.scaleMultiplier
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlin.math.roundToInt

/** Of a row's height. */
private const val ICON = 0.42f
/** A tick, arrow or sign. */
private const val MARK = 0.36f
/** With a picture. */
private const val PICTURE_ROW = 1.25f
/** Of its height. */
private const val PICTURE_WIDTH = 1.5f
private const val SCALE_CARD = 3.4f

private val PICTURE_CORNER = 12.dp
private val SCALE_TRACK = 56.dp
private val SCALE_TRACK_CORNER = 16.dp
private val SCALE_THUMB = DpSize(72.dp, 4.dp)

/** Its setting's row, with the value in use, pictured. */
@Composable
internal fun SettingRow(look: ItemLook.Setting, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val title = stringResource(look.setting.title)
    val colors = highlight(on)
    val pad = HomeDash.pad
    val settings = HomeDash.settings
    @Composable
    fun Pictured(value: String, picture: @Composable (Modifier) -> Unit) =
        PictureRow(title, value, colors, row, modifier, onClick, picture) { Chevron(colors, row) }
    when (look.setting) {
        QuickSetting.MAPPING -> if (pad != null) Pictured(pad.current.name) {
            Box(it.background(Palette.background), Alignment.Center) { ModeGlyph(pad.current, Palette.text, Modifier.fillMaxHeight(0.8f).aspectRatio(1f)) }
        }
        QuickSetting.SCALE -> if (settings != null) Pictured(settings.scale.label()) { SmallRows(settings.scale.percent / 100f, it) }
        QuickSetting.THEME -> if (settings != null) Pictured(stringResource(settings.theme.title)) { ThemePicture(settings.theme, it) }
        QuickSetting.DISCONNECT -> IconRow(title, look.setting.icon, colors, row, modifier, onClick) { Chevron(colors, row) }
    }
}

@Composable
private fun Chevron(colors: Highlight, row: Dp) =
    Icon(painterResource(UiR.drawable.ic_sl_chevron), null, Modifier.size(row * MARK), tint = colors.content.copy(alpha = 0.85f))

@Composable
internal fun ChoiceRow(look: ItemLook.Choice, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) =
    IconRow(stringResource(look.title), look.icon, highlight(on), row, modifier, onClick)

@Composable
private fun IconRow(
    title: String, icon: Int, colors: Highlight, row: Dp, modifier: Modifier, onClick: () -> Unit, end: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().height(row).tappable(RoundedCornerShape(ITEM_CORNER), onClick = onClick).background(colors.fill)
            .padding(horizontal = row * ROW_PADDING),
        Arrangement.spacedBy(row * ROW_PADDING), Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(row * ICON), tint = colors.content)
        Text(
            title, Modifier.weight(1f),
            style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold, colors.content), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        end()
    }
}

/** [value] is under the title. */
@Composable
private fun PictureRow(
    title: String, value: String?, colors: Highlight, row: Dp, modifier: Modifier, onClick: () -> Unit,
    picture: @Composable (Modifier) -> Unit, end: @Composable () -> Unit,
) {
    val height = row * PICTURE_ROW
    val inset = ITEM_CORNER - PICTURE_CORNER
    val shape = RoundedCornerShape(PICTURE_CORNER)
    Row(
        modifier.fillMaxWidth().height(height).tappable(RoundedCornerShape(ITEM_CORNER), onClick = onClick).background(colors.fill)
            .padding(start = inset, top = inset, bottom = inset, end = row * ROW_PADDING),
        Arrangement.spacedBy(row * ROW_PADDING), Alignment.CenterVertically,
    ) {
        picture(
            Modifier.fillMaxHeight().width((height - inset * 2) * PICTURE_WIDTH).clip(shape).border(1.dp, colors.content.copy(alpha = 0.3f), shape),
        )
        Column(Modifier.weight(1f)) {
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
internal fun HeadingText(heading: Heading, row: Dp, modifier: Modifier) = Text(
    listOfNotNull(stringResource(heading.title), heading.of).joinToString(" · "),
    modifier.padding(start = ITEM_CORNER - PICTURE_CORNER, bottom = 8.dp),
    style = flatText((row.value * 0.26f).sp, FontWeight.SemiBold, Palette.textSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis,
)

@Composable
internal fun PageTitle(look: ItemLook.PageTitle, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height((row * 0.75f).coerceAtLeast(48.dp)).tappable(CircleShape, onClick = onClick).padding(start = 8.dp, end = 20.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Icon(painterResource(UiR.drawable.ic_sl_arrow_back), stringResource(R.string.back), Modifier.size(row * MARK), tint = Palette.text)
        Text(stringResource(look.setting.title), style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold), maxLines = 1)
    }
}

/** With the dash drawn small in its colours. */
@Composable
internal fun ThemeCard(look: ItemLook.ThemeChoice, on: Boolean, row: Dp, modifier: Modifier, onClick: () -> Unit) {
    val colors = highlight(on)
    PictureRow(stringResource(look.theme.title), null, colors, row, modifier, onClick, { ThemePicture(look.theme, it) }) {
        if (look.current) Icon(
            painterResource(UiR.drawable.ic_sl_tick), stringResource(R.string.mode_in_use), Modifier.size(row * MARK),
            tint = if (on) colors.content else Palette.accent,
        )
    }
}

private val upperLeft = GenericShape { size, _ ->
    lineTo(size.width, 0f)
    lineTo(0f, size.height)
    close()
}

/** System's is half of each. */
@Composable
fun ThemePicture(theme: Theme, modifier: Modifier) {
    Box(modifier) {
        if (theme != Theme.LIGHT) CompositionLocalProvider(LocalDark provides true) { SmallDash(Modifier.fillMaxSize()) }
        if (theme != Theme.DARK) CompositionLocalProvider(LocalDark provides false) {
            SmallDash(if (theme == Theme.SYSTEM) Modifier.fillMaxSize().clip(upperLeft) else Modifier.fillMaxSize())
        }
    }
}

/** Of a small dash's height, from one row to the next. */
private const val SMALL_PITCH = 1 / 3.4f

private fun DrawScope.pill(x: Float, y: Float, width: Float, height: Float, color: Color) =
    drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(height * 0.35f))

/** The [index]th at [pitch], its words [length] long. */
private fun DrawScope.smallRow(index: Int, pitch: Float, length: Float, fill: Color, content: Color) {
    val height = pitch * 0.8f
    val margin = pitch * 0.3f
    val top = margin + pitch * index
    pill(margin, top, size.width - margin * 2, height, fill)
    drawCircle(content, height * 0.2f, Offset(margin + height * 0.6f, top + height / 2))
    pill(margin + height * 1.1f, top + height * 0.39f, length, height * 0.22f, content)
}

/** Two rows, the first highlighted, over the menu bar. */
@Composable
private fun SmallDash(modifier: Modifier) {
    val (background, card, accent) = Triple(Palette.background, Palette.card, Palette.accent)
    val (text, onAccent, tonal) = Triple(Palette.text, Palette.onAccent, Palette.tonal)
    Canvas(modifier.background(background)) {
        val pitch = size.height * SMALL_PITCH
        val height = pitch * 0.8f
        smallRow(0, pitch, size.width * 0.45f, accent, onAccent)
        smallRow(1, pitch, size.width * 0.33f, card, text)
        val bar = pitch * 2.3f + height / 2
        pill(size.width / 2 - height * 0.75f, bar - height * 0.3f, height * 1.5f, height * 0.6f, tonal)
        for (side in listOf(-1, 1)) drawCircle(text.copy(alpha = 0.6f), height * 0.16f, Offset(size.width * (0.5f + side * 0.3f), bar))
    }
}

/** As many as fit at [scale]. */
@Composable
private fun SmallRows(scale: Float, modifier: Modifier) {
    val (background, card, accent) = Triple(Palette.background, Palette.card, Palette.accent)
    val (text, onAccent) = Palette.text to Palette.onAccent
    val shown by animateFloatAsState(scale, dashMotion.defaultSpatialSpec(), label = "scale")
    Canvas(modifier.background(background)) {
        // A spring may overshoot the smallest.
        val pitch = size.height * SMALL_PITCH * shown.coerceAtLeast(0.2f)
        for (i in 0..(size.height / pitch).toInt()) {
            val length = pitch * (if (i % 2 == 0) 1.8f else 1.3f)
            smallRow(i, pitch, length, if (i == 0) accent else card, if (i == 0) onAccent else text)
        }
    }
}

@Composable
private fun DashScale.label() = "${scaleMultiplier(percent)}×"

/** A bar the device's buttons move, or touch by it or its [steps]: larger, then smaller. */
@Composable
internal fun ScaleCard(steps: List<DashItem>, row: Dp, modifier: Modifier, onTouch: (DashItem) -> Unit) {
    val scale = HomeDash.settings?.scale ?: return
    Row(
        modifier.fillMaxWidth().height(row * SCALE_CARD).clip(RoundedCornerShape(ITEM_CORNER)).background(Palette.card).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            scale.label(), Modifier.weight(1f), style = flatText((row.value * 0.75f).sp, FontWeight.SemiBold),
            textAlign = TextAlign.Center, maxLines = 1,
        )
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
