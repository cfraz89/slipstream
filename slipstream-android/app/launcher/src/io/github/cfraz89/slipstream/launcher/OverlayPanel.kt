package io.github.cfraz89.slipstream.launcher

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeRect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import io.github.cfraz89.slipstream.DrawableImage
import io.github.cfraz89.slipstream.Loadable
import io.github.cfraz89.slipstream.Loaded
import io.github.cfraz89.slipstream.PadPicture
import io.github.cfraz89.slipstream.PadPlace
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlin.math.abs

internal val overlayMotion = MotionScheme.expressive()

private val MARGIN = 16.dp
private val ROW_MIN = 60.dp
private val ROW_MAX = 80.dp
/** Rows to a screen, between those sizes. */
private const val ROWS = 7
/** With the gap after it, of a row. */
private const val PITCH = 1.1f
private val CARD_MIN = 190.dp
private val CARD_MAX = 270.dp
private val LIST_MAX = 720.dp
/** Past the list's first and last rows. */
private val LIST_END = 12.dp

/** Around the menu bar, as around the navbar. */
private val BAR_MARGIN = 6.dp
private val BAR_CORNER = 28.dp
private val BAR_HEIGHT = 76.dp
private val BAR_WIDTH = 112.dp
/** With labels beside the icons, where they fit. */
private val BAR_HEIGHT_WIDE = 64.dp
private val WIDE = 760.dp
private val CLOSE = 56.dp
private val TAB_ICON = 26.dp
private val TAB_PILL_WIDTH = 64.dp
private val TAB_PILL_HEIGHT = 34.dp
private val TAB_LABEL_HEIGHT = 22.dp
/** The least of each before labels go beside the icons. */
private val TAB_PILL_MIN = 24.dp
private val TAB_LABEL_MIN = 16.dp
private const val LABEL = 16f
private const val LABEL_WIDE = 20f
private const val LABEL_MIN = 11f

/** How each menu fits its cell of the bar, its label under its icon or [beside] it. */
private data class TabFit(val beside: Boolean, val pill: Dp, val label: Dp, val size: Float) {
    val icon get() = if (beside) minOf(TAB_ICON, pill) else TAB_ICON * (pill / TAB_PILL_HEIGHT)
    val gap get() = if (size == LABEL_WIDE) 8.dp else 6.dp

    companion object {
        /** Short of [height], the icon gives way before the label. */
        fun of(wide: Boolean, height: Dp): TabFit = when {
            wide -> TabFit(true, height - 16.dp, TAB_LABEL_HEIGHT, LABEL_WIDE)
            height < TAB_PILL_MIN + TAB_LABEL_MIN -> TabFit(true, (height - 4.dp).coerceAtLeast(0.dp), TAB_LABEL_HEIGHT, LABEL)
            else -> {
                val pill = (height - TAB_LABEL_HEIGHT).coerceIn(TAB_PILL_MIN, TAB_PILL_HEIGHT)
                val label = minOf(TAB_LABEL_HEIGHT, height - pill)
                TabFit(false, pill, label, LABEL * (label / TAB_LABEL_HEIGHT))
            }
        }
    }
}

/** Unshadowed: the overlay is shaded already. */
@Composable
internal fun flatText(size: TextUnit, weight: FontWeight = FontWeight.Medium, color: Color = Palette.text) =
    hudText(size, weight, color).copy(shadow = null)

/** Runs [progress] from 0 to 1 as the overlay opens, and back; [moving] until it settles. */
internal class Entry(val progress: () -> Float, val moving: () -> Boolean) {
    val alpha get() = progress().coerceIn(0f, 1f)
}

/** [entry]'s apps fly between the taskbar and [rows], where the list has their icons. */
private class Flight(val entry: Entry) {
    val rows = HashMap<String, Rect>()

    fun flies(app: String) = entry.moving() && app in HomeBars.taskbar
}

/** A section and the menu bar, below the status bar's [top]. */
@Composable
internal fun OverlayPanel(dock: HomeBars.Dock, top: Dp, entry: Entry) {
    // Kept as it was while it closes.
    var place by remember { mutableStateOf(HomeOverlay.place ?: OverlayState.Open().place) }
    HomeOverlay.place?.let { place = it }
    var closable by remember { mutableStateOf(HomeOverlay.covered) }
    if (HomeOverlay.isOpen) closable = HomeOverlay.covered
    val flight = remember(entry) { Flight(entry) }
    BoxWithConstraints(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { if (HomeOverlay.covered) HomeOverlay.close() },
    ) {
        val wide = !dock.side.vertical && maxWidth >= WIDE
        val thickness = when {
            dock.side.vertical -> BAR_WIDTH
            wide -> BAR_HEIGHT_WIDE
            else -> BAR_HEIGHT
        }
        val beside = thickness + BAR_MARGIN * 2
        val clear = Modifier.padding(
            start = if (dock.side == Side.LEFT) beside else 0.dp,
            top = if (dock.side == Side.TOP) top + beside else top,
            end = if (dock.side == Side.RIGHT) beside else 0.dp,
            bottom = if (dock.side == Side.BOTTOM) beside else 0.dp,
        )
        Column(clear.fillMaxSize().padding(horizontal = MARGIN), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.weight(1f).widthIn(max = LIST_MAX)) {
                val row = (maxHeight / ROWS / PITCH).coerceIn(ROW_MIN, ROW_MAX)
                Sections(place, dock.side, row, flight)
            }
            GuideCard(Modifier.widthIn(max = LIST_MAX).graphicsLayer { alpha = entry.alpha })
        }
        val bar = with(LocalDensity.current) {
            val margin = BAR_MARGIN.toPx()
            val across = thickness.toPx()
            val area = Rect(margin, top.toPx() + margin, constraints.maxWidth - margin, constraints.maxHeight - margin)
            when (dock.side) {
                Side.LEFT -> area.copy(right = area.left + across)
                Side.TOP -> area.copy(bottom = area.top + across)
                Side.RIGHT -> area.copy(left = area.right - across)
                Side.BOTTOM -> area.copy(top = area.bottom - across)
            }
        }
        MenuBar(dock, bar, wide, place.section, closable, entry)
        if (place.section == Section.SHORTCUTS) FlyingIcons(flight)
    }
}

/** Where the menu bar at [bar] grows from: the navbar, else past its edge. */
private fun HomeBars.Dock.origin(bar: Rect): Rect = navbar?.let { (if (it.flattened.value) it.flat else null) ?: it.rect }?.toComposeRect()
    ?: when (side) {
        Side.LEFT -> bar.translate(-bar.right, 0f)
        Side.TOP -> bar.translate(0f, -bar.bottom)
        Side.RIGHT -> bar.translate(bar.width * 1.5f, 0f)
        Side.BOTTOM -> bar.translate(0f, bar.height * 1.5f)
    }

@Composable
private fun MenuBar(dock: HomeBars.Dock, bar: Rect, wide: Boolean, section: Section, closable: Boolean, entry: Entry) {
    val density = LocalDensity.current
    Box(
        Modifier.fillMaxSize().drawBehind {
            val at = lerp(dock.origin(bar), bar, entry.progress())
            val corner = lerp(dock.navbar?.corner ?: BAR_CORNER.toPx(), BAR_CORNER.toPx(), entry.alpha)
            drawRoundRect(Color(dock.tint), at.topLeft, at.size, CornerRadius(corner), alpha = entry.alpha)
        },
    )
    with(density) {
        Box(
            Modifier.offset { IntOffset(bar.left.toInt(), bar.top.toInt()) }.size(bar.width.toDp(), bar.height.toDp())
                .graphicsLayer {
                    alpha = entry.alpha
                    val scale = lerp(0.9f, 1f, entry.progress())
                    scaleX = scale
                    scaleY = scale
                }
                // Between its buttons it takes no touches for what's behind.
                .clickable(remember { MutableInteractionSource() }, null) {},
        ) {
            if (dock.side.vertical) {
                Column(Modifier.fillMaxSize().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Close(closable)
                    Tabs(section, vertical = true, wide = false, Modifier.weight(1f))
                }
            } else {
                Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Close(closable)
                    Tabs(section, vertical = false, wide, Modifier.weight(1f))
                }
            }
        }
    }
}

/** For touch; the device's buttons close it by going out. */
@Composable
private fun Close(on: Boolean) {
    AnimatedVisibility(
        on,
        enter = expandIn(overlayMotion.defaultSpatialSpec()) + fadeIn(overlayMotion.defaultEffectsSpec()) +
            scaleIn(overlayMotion.defaultSpatialSpec(), 0.6f),
        exit = shrinkOut(overlayMotion.fastSpatialSpec()) + fadeOut(overlayMotion.fastEffectsSpec()) +
            scaleOut(overlayMotion.fastSpatialSpec(), 0.6f),
    ) {
        Box(Modifier.size(CLOSE).tappable(CircleShape) { HomeOverlay.close() }, contentAlignment = Alignment.Center) {
            Icon(painterResource(UiR.drawable.ic_sl_close), stringResource(R.string.close), Modifier.size(TAB_ICON), tint = Palette.text)
        }
    }
}

/** The menus, one pill sliding between them; [wide] has labels beside the icons. */
@Composable
private fun Tabs(section: Section, vertical: Boolean, wide: Boolean, modifier: Modifier) {
    val menus = HomeOverlay.sections
    val at by animateFloatAsState(menus.indexOf(section).coerceAtLeast(0).toFloat(), overlayMotion.defaultSpatialSpec(), label = "menu")
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = if (vertical) maxWidth else maxWidth / menus.size
        val height = if (vertical) maxHeight / menus.size else maxHeight
        val fit = TabFit.of(wide, height)
        val pillWidth = if (fit.beside) width - 8.dp else minOf(TAB_PILL_WIDTH, width)
        val pillTop = (height - fit.pill - if (fit.beside) 0.dp else fit.label) / 2
        val label = labelSize(menus, fit.size, if (fit.beside) width - fit.icon - fit.gap * 4 else width - 4.dp)
        Box(
            Modifier.offset {
                val along = (if (vertical) height else width).toPx() * at
                val x = ((width - pillWidth) / 2).toPx() + if (vertical) 0f else along
                val y = pillTop.toPx() + if (vertical) along else 0f
                IntOffset(x.toInt(), y.toInt())
            }.size(pillWidth, fit.pill).background(Palette.tonal, CircleShape),
        )
        menus.forEachIndexed { i, menu ->
            val cell = Modifier.offset(if (vertical) 0.dp else width * i, if (vertical) height * i else 0.dp).size(width, height)
            Tab(menu, menu == section, fit, pillTop, label, cell)
        }
    }
}

/** One size for them all: [size], or what the longest needs to fit [room]. */
@Composable
private fun labelSize(menus: List<Section>, size: Float, room: Dp): TextUnit {
    val measurer = rememberTextMeasurer()
    val style = flatText(size.sp, FontWeight.SemiBold)
    val longest = menus.map { stringResource(it.title) }.maxOf { measurer.measure(it, style, softWrap = false).size.width }
    val fits = with(LocalDensity.current) { room.toPx() } / longest
    return (size * fits.coerceAtMost(1f)).coerceAtLeast(LABEL_MIN).sp
}

@Composable
private fun Tab(menu: Section, on: Boolean, fit: TabFit, pillTop: Dp, labelSize: TextUnit, modifier: Modifier) {
    val title = stringResource(menu.title)
    val tint by animateColorAsState(if (on) Palette.onTonal else Palette.textSecondary, overlayMotion.defaultEffectsSpec(), label = "tint")
    val scale by animateFloatAsState(if (on) 1.12f else 1f, overlayMotion.fastSpatialSpec(), label = "icon")
    val waiting = menu == Section.NOTIFICATIONS && Notifications.groups.isNotEmpty()
    val pad = HomeOverlay.pad.takeIf { menu == Section.BUTTONS }
    val icon = @Composable {
        Box(contentAlignment = Alignment.Center) {
            val look = Modifier.size(fit.icon).graphicsLayer { scaleX = scale; scaleY = scale }
            if (pad != null) {
                val shown = padColors(tint.copy(alpha = 0.35f)).copy(middle = Color.Transparent, lit = tint)
                PadPicture(pad.shape, pad.current.labels.keys, pad.current.moves, shown, look, marked = false)
            } else {
                Icon(painterResource(menu.icon), null, look, tint = tint)
            }
            if (waiting) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(Palette.accent, CircleShape))
        }
    }
    val label = @Composable {
        Text(title, style = flatText(labelSize, FontWeight.SemiBold, tint), maxLines = 1, softWrap = false)
    }
    Box(
        modifier.semantics { selected = on; role = Role.Tab }.tappable(RoundedCornerShape(BAR_CORNER - 4.dp)) { HomeOverlay.touch(menu) },
        contentAlignment = Alignment.TopCenter,
    ) {
        if (fit.beside) {
            Row(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterVertically) {
                icon()
                Spacer(Modifier.width(fit.gap))
                label()
            }
        } else {
            Column(Modifier.padding(top = pillTop), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(fit.pill), contentAlignment = Alignment.Center) { icon() }
                Box(Modifier.height(fit.label), contentAlignment = Alignment.Center) { label() }
            }
        }
    }
}

/** The taskbar's icons on their way to their rows, over everything. */
@Composable
private fun FlyingIcons(flight: Flight) {
    for (app in HomeOverlay.apps) {
        DrawableImage(
            app.icon,
            Modifier.size(ROW_MAX * ROW_ICON).graphicsLayer {
                val from = HomeBars.taskbar[app.entry]
                val to = flight.rows[app.entry]
                if (from == null || to == null || !flight.flies(app.entry)) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val at = lerp(from, to, flight.entry.progress())
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = at.left
                translationY = at.top
                scaleX = at.width / size.width
                scaleY = at.height / size.height
            },
        )
    }
}

/** [place]'s section, sliding the way the menu bar's pill goes. */
@Composable
private fun Sections(place: Place, side: Side, row: Dp, flight: Flight) {
    AnimatedContent(
        place.section,
        Modifier.fillMaxSize(),
        transitionSpec = {
            // Wrapping round carries on the same way.
            val menus = HomeOverlay.sections
            val step = menus.indexOf(targetState) - menus.indexOf(initialState)
            val on = if (menus.size > 2 && abs(step) == menus.lastIndex) step < 0 else step > 0
            val way = if (on) 1 else -1
            fun away(by: Int, width: Int, height: Int) = if (side.vertical) IntOffset(0, by * height / 3) else IntOffset(by * width / 3, 0)
            (slideIn(overlayMotion.defaultSpatialSpec()) { away(way, it.width, it.height) } + fadeIn(overlayMotion.defaultEffectsSpec())) togetherWith
                (slideOut(overlayMotion.defaultSpatialSpec()) { away(-way, it.width, it.height) } + fadeOut(overlayMotion.fastEffectsSpec()))
        },
        label = "section",
    ) { section ->
        val apps = HomeOverlay.allApps
        val items by remember(section) { derivedStateOf { HomeOverlay.items(section) } }
        val whole = Modifier.fillMaxSize().graphicsLayer { alpha = flight.entry.alpha }
        when {
            section == Section.MEDIA -> Player(items, whole)
            section == Section.ALL_APPS && apps !is Loadable.Loaded -> Loaded(
                apps, whole, color = Palette.accent,
                failed = { Notice(UiR.drawable.ic_sl_warning, stringResource(R.string.apps_failed), it.message, whole) },
            ) {}
            items.isEmpty() -> Notice(
                section.icon, stringResource(if (section == Section.NOTIFICATIONS) R.string.no_notifications else R.string.no_apps), null, whole,
            )
            else -> SectionItems(if (place.section == section) place else Place.Start(section), items, row, flight)
        }
    }
}

@Composable
private fun SectionItems(place: Place, items: List<OverlayItem>, row: Dp, flight: Flight) {
    val section = place.section
    val chosen = HomeOverlay.keys().indexOf(place) ?: 0
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val card = ((maxHeight - LIST_END * 2 - row / 10) / 2).coerceIn(CARD_MIN, CARD_MAX)
        val centre = with(LocalDensity.current) { ((maxHeight - row) / 2).roundToPx() }
        val list = rememberLazyListState(chosen, -centre)
        LaunchedEffect(chosen, items.getOrNull(chosen)?.look) { list.centre(chosen) }
        LazyColumn(
            Modifier.fillMaxSize(), list,
            contentPadding = PaddingValues(vertical = LIST_END),
            verticalArrangement = Arrangement.Center,
        ) {
            itemsIndexed(items, key = { _, item -> item.key.name }) { index, item ->
                val flies = section == Section.SHORTCUTS
                Box(
                    Modifier.animateItem().padding(top = if (index == 0) 0.dp else item.look.gap(row))
                        .then(if (flies) Modifier.iconPlaced(row) { flight.rows[item.key.name] = it } else Modifier),
                ) {
                    ItemView(item, index == chosen, row, card, flight.entry, { flies && flight.flies(item.key.name) }) {
                        HomeOverlay.touch(section, item)
                    }
                }
            }
        }
    }
}

/** Brings the item at [index] to the middle, as near as the list's ends allow. */
private suspend fun LazyListState.centre(index: Int) {
    fun off() = layoutInfo.run {
        visibleItemsInfo.firstOrNull { it.index == index }?.let { it.offset + it.size / 2f - (viewportStartOffset + viewportEndOffset) / 2f }
    }
    if (off() == null) {
        animateScrollToItem(index)
        off()?.let { scrollBy(it) }
    } else {
        off()?.let { animateScrollBy(it, overlayMotion.defaultSpatialSpec()) }
    }
}

/** Tells [onPlaced] where a [row] here has its icon. */
@Composable
private fun Modifier.iconPlaced(row: Dp, onPlaced: (Rect) -> Unit): Modifier {
    val height = with(LocalDensity.current) { row.toPx() }
    return onGloballyPositioned {
        val inset = Offset(height * ROW_PADDING, height * (1 - ROW_ICON) / 2)
        onPlaced(Rect(it.positionInRoot() + inset, Size(height * ROW_ICON, height * ROW_ICON)))
    }
}

/** In place of a section's items: it has none, or why it can't show them. */
@Composable
internal fun Notice(icon: Int, title: String, reason: String?, modifier: Modifier) {
    Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(painterResource(icon), null, Modifier.size(48.dp), tint = Palette.textSecondary)
        Spacer(Modifier.height(12.dp))
        Text(title, style = flatText(24.sp, color = Palette.text))
        if (reason != null) Text(reason, style = flatText(18.sp, color = Palette.textSecondary))
    }
}

@Composable
private fun GuideCard(modifier: Modifier) {
    AnimatedContent(
        HomeOverlay.guideStep?.takeIf { LauncherPreview.profile == null },
        modifier,
        transitionSpec = {
            (slideInVertically(overlayMotion.defaultSpatialSpec()) { it } + fadeIn(overlayMotion.defaultEffectsSpec())) togetherWith
                (slideOutVertically(overlayMotion.fastSpatialSpec()) { it } + fadeOut(overlayMotion.fastEffectsSpec()))
        },
        label = "guide",
    ) { step ->
        if (step == null) return@AnimatedContent
        val pad = HomeOverlay.pad
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(28.dp)).background(Palette.tonal).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (pad != null) {
                PadPicture(pad.shape, pad.current.labels.keys, pad.pressed(step), padColors(), Modifier.size(84.dp))
                Spacer(Modifier.width(MARGIN))
            }
            Text(guideText(step, pad), Modifier.weight(1f), style = flatText(22.sp, FontWeight.SemiBold, Palette.onTonal))
            Icon(
                painterResource(UiR.drawable.ic_sl_close), stringResource(R.string.guide_skip),
                Modifier.size(56.dp).tappable(CircleShape) { HomeOverlay.skipGuide() }.padding(16.dp), tint = Palette.onTonal,
            )
        }
    }
}

/** What [step] has the rider press. */
private fun OverlayPad.pressed(step: GuideStep): Set<PadPlace> = when (step) {
    GuideStep.MOVE -> listOf(keys[OverlayKey.UP], keys[OverlayKey.DOWN])
    GuideStep.REOPEN -> listOf(current.opener)
    else -> listOf(keys[step.key])
}.mapNotNull { it?.place }.toSet()

@Composable
private fun guideText(step: GuideStep, pad: OverlayPad?): String {
    val press = pad?.keys?.get(step.key)?.title.orEmpty()
    return when (step) {
        GuideStep.MOVE -> stringResource(R.string.guide_move)
        GuideStep.NEXT_MENU -> stringResource(R.string.guide_next_menu, press)
        GuideStep.GO_IN -> stringResource(R.string.guide_go_in, press)
        GuideStep.REOPEN -> stringResource(R.string.guide_reopen, pad?.current?.opener?.title.orEmpty(), pad?.keys?.get(OverlayKey.IN)?.title.orEmpty().lowercase())
        GuideStep.GO_OUT -> stringResource(R.string.guide_go_out, press)
        GuideStep.TOUCH -> stringResource(R.string.guide_touch)
    }
}

/** The mode just changed to, for a moment. */
@Composable
internal fun ModePill(mode: OverlayMode?) {
    AnimatedContent(
        mode,
        Modifier.fillMaxSize(),
        transitionSpec = {
            (scaleIn(overlayMotion.defaultSpatialSpec(), 0.7f) + fadeIn(overlayMotion.fastEffectsSpec())) togetherWith
                (scaleOut(overlayMotion.fastSpatialSpec(), 0.85f) + fadeOut(overlayMotion.fastEffectsSpec()))
        },
        contentAlignment = Alignment.Center,
        label = "mode",
    ) { shown ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (shown == null) return@Box
            Row(
                Modifier.clip(RoundedCornerShape(44.dp)).background(Palette.accent).padding(start = 18.dp, top = 14.dp, end = 28.dp, bottom = 14.dp),
                Arrangement.spacedBy(MARGIN), Alignment.CenterVertically,
            ) {
                val colors = padColors(Palette.onAccent).copy(lit = Palette.text)
                HomeOverlay.pad?.let { PadPicture(it.shape, shown.labels.keys, shown.moves, colors, Modifier.size(84.dp)) }
                Column {
                    Text(shown.name, style = flatText(30.sp, FontWeight.SemiBold, Palette.onAccent), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    shown.opener?.let { Text(stringResource(R.string.mode_opener, it.title), style = flatText(19.sp, color = Palette.onAccent), maxLines = 1) }
                }
            }
        }
    }
}
