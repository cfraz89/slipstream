package io.github.cfraz89.slipstream.launcher

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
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
import io.github.cfraz89.slipstream.PadPlace
import io.github.cfraz89.slipstream.PadRing
import io.github.cfraz89.slipstream.ui.R as UiR

internal val overlayMotion = MotionScheme.expressive()

private val MARGIN = 16.dp
private val ROW_MIN = 60.dp
private val ROW_MAX = 80.dp
private val ROW_GAP = 6.dp
/** Rows to a screen, between those sizes. */
private const val ROWS = 7
private val LIST_MAX = 720.dp
/** Past the list's first and last rows. */
private val LIST_END = 12.dp
/** Of a row's height. */
private const val ROW_PADDING = 0.2f
private const val ROW_ICON = 0.6f

/** Around the menu bar, as around the navbar. */
private val BAR_MARGIN = 6.dp
private val BAR_CORNER = 28.dp
private val BAR_HEIGHT = 76.dp
private val BAR_WIDTH = 104.dp
/** With labels beside the icons, where they fit. */
private val BAR_HEIGHT_WIDE = 64.dp
private val WIDE = 640.dp
private val CLOSE = 56.dp
private val TAB_ICON = 26.dp
private val TAB_PILL_WIDTH = 64.dp
private val TAB_PILL_HEIGHT = 34.dp
private val TAB_LABEL_HEIGHT = 22.dp

/** Unshadowed: the overlay is shaded already. */
@Composable
private fun flatText(size: TextUnit, weight: FontWeight = FontWeight.Medium, color: Color = Palette.text) =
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
                val row = (maxHeight / ROWS - ROW_GAP).coerceIn(ROW_MIN, ROW_MAX)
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
        if (place.section == Section.APPS) FlyingIcons(flight)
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
    val at by animateFloatAsState(section.ordinal.toFloat(), overlayMotion.defaultSpatialSpec(), label = "menu")
    BoxWithConstraints(modifier.fillMaxSize()) {
        val count = Section.entries.size
        val width = if (vertical) maxWidth else maxWidth / count
        val height = if (vertical) maxHeight / count else maxHeight
        val pillWidth = if (wide) width - 8.dp else minOf(TAB_PILL_WIDTH, width)
        val pillHeight = if (wide) height - 16.dp else TAB_PILL_HEIGHT
        val pillTop = if (wide) 8.dp else (height - TAB_PILL_HEIGHT - TAB_LABEL_HEIGHT) / 2
        Box(
            Modifier.offset {
                val along = (if (vertical) height else width).toPx() * at
                val x = ((width - pillWidth) / 2).toPx() + if (vertical) 0f else along
                val y = pillTop.toPx() + if (vertical) along else 0f
                IntOffset(x.toInt(), y.toInt())
            }.size(pillWidth, pillHeight).background(Palette.tonal, CircleShape),
        )
        for (menu in Section.entries) {
            val cell = Modifier.offset(if (vertical) 0.dp else width * menu.ordinal, if (vertical) height * menu.ordinal else 0.dp)
                .size(width, height)
            Tab(menu, menu == section, wide, pillTop, cell)
        }
    }
}

@Composable
private fun Tab(menu: Section, on: Boolean, wide: Boolean, pillTop: Dp, modifier: Modifier) {
    val tint by animateColorAsState(if (on) Palette.onTonal else Palette.textSecondary, overlayMotion.defaultEffectsSpec(), label = "tint")
    val scale by animateFloatAsState(if (on) 1.12f else 1f, overlayMotion.fastSpatialSpec(), label = "icon")
    val waiting = menu == Section.NOTIFICATIONS && Notifications.items.isNotEmpty()
    val icon = @Composable {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(menu.icon), null, Modifier.size(TAB_ICON).graphicsLayer { scaleX = scale; scaleY = scale }, tint = tint)
            if (waiting) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(Palette.accent, CircleShape))
        }
    }
    val label = @Composable {
        Text(
            stringResource(menu.title), style = flatText(if (wide) 20.sp else 16.sp, FontWeight.SemiBold, tint),
            maxLines = 1, softWrap = false,
        )
    }
    Box(
        modifier.semantics { selected = on; role = Role.Tab }.tappable(RoundedCornerShape(BAR_CORNER - 4.dp)) { HomeOverlay.touch(menu) },
        contentAlignment = Alignment.TopCenter,
    ) {
        if (wide) {
            Row(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterVertically) {
                icon()
                Spacer(Modifier.width(8.dp))
                label()
            }
        } else {
            Column(Modifier.padding(top = pillTop), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(TAB_PILL_HEIGHT), contentAlignment = Alignment.Center) { icon() }
                Box(Modifier.height(TAB_LABEL_HEIGHT), contentAlignment = Alignment.Center) { label() }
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
            val last = Section.entries.lastIndex
            val step = targetState.ordinal - initialState.ordinal
            val on = if (step == last || step == -last) step < 0 else step > 0
            val way = if (on) 1 else -1
            fun away(by: Int, width: Int, height: Int) = if (side.vertical) IntOffset(0, by * height / 3) else IntOffset(by * width / 3, 0)
            (slideIn(overlayMotion.defaultSpatialSpec()) { away(way, it.width, it.height) } + fadeIn(overlayMotion.defaultEffectsSpec())) togetherWith
                (slideOut(overlayMotion.defaultSpatialSpec()) { away(-way, it.width, it.height) } + fadeOut(overlayMotion.fastEffectsSpec()))
        },
        label = "section",
    ) { section ->
        val apps = HomeOverlay.allApps
        if (section == Section.ALL_APPS && apps !is Loadable.Loaded) {
            Loaded(apps, Modifier.fillMaxSize(), color = Palette.accent) {}
        } else {
            SectionItems(if (place.section == section) place else Place.Start(section), row, flight)
        }
    }
}

@Composable
private fun SectionItems(place: Place, row: Dp, flight: Flight) {
    val section = place.section
    val items by remember(section) { derivedStateOf { HomeOverlay.items(section) } }
    if (items.isEmpty()) {
        Empty(section, row, Modifier.graphicsLayer { alpha = flight.entry.alpha })
        return
    }
    val chosen = OverlayKeys(mapOf(section to items.map { it.key }), HomeOverlay.previous).indexOf(place) ?: 0
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val centre = with(LocalDensity.current) { ((maxHeight - row) / 2).roundToPx() }
        val list = rememberLazyListState()
        var scrolled by remember { mutableStateOf(false) }
        LaunchedEffect(chosen) {
            if (scrolled) list.animateScrollToItem(chosen, -centre) else list.scrollToItem(chosen, -centre)
            scrolled = true
        }
        LazyColumn(
            Modifier.fillMaxSize(), list,
            contentPadding = PaddingValues(vertical = LIST_END),
            verticalArrangement = Arrangement.spacedBy(ROW_GAP, Alignment.CenterVertically),
        ) {
            itemsIndexed(items, key = { _, item -> item.key.name }) { index, item ->
                val flies = section == Section.APPS
                Box(Modifier.animateItem().then(if (flies) Modifier.iconPlaced(row) { flight.rows[item.key.name] = it } else Modifier)) {
                    ItemRow(item, index == chosen, row, flight.entry, { flies && flight.flies(item.key.name) }) {
                        HomeOverlay.touch(section, item)
                    }
                }
            }
        }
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

@Composable
private fun Empty(section: Section, row: Dp, modifier: Modifier) {
    val text = when (section) {
        Section.APPS, Section.ALL_APPS -> R.string.no_apps
        Section.NOTIFICATIONS -> R.string.no_notifications
        Section.MEDIA -> R.string.no_media
    }
    Column(modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(painterResource(section.icon), null, Modifier.size(row * ROW_ICON), tint = Palette.textSecondary)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(text), style = flatText((row.value * 0.31f).sp, color = Palette.textSecondary))
    }
}

/** With its icon left out while it [flies]. */
@Composable
private fun ItemRow(item: OverlayItem, on: Boolean, row: Dp, entry: Entry, flies: () -> Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (on) Palette.accent else Palette.card, overlayMotion.fastEffectsSpec(), label = "fill")
    val content by animateColorAsState(if (on) Palette.onAccent else Palette.text, overlayMotion.fastEffectsSpec(), label = "content")
    val corner by animateDpAsState(if (on) row / 2 else row / 4, overlayMotion.fastSpatialSpec(), label = "corner")
    val inset by animateDpAsState(if (on) 0.dp else 10.dp, overlayMotion.fastSpatialSpec(), label = "inset")
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Row(
        Modifier.fillMaxWidth().height(row).padding(end = inset.coerceAtLeast(0.dp))
            // Grows out from its icon.
            .graphicsLayer {
                alpha = entry.alpha
                scaleX = lerp(0.6f, 1f, entry.progress())
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .semantics { selected = on }
            .tappable(shape, onClick = onClick).background(fill)
            .padding(horizontal = row * ROW_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val size = row * ROW_ICON
        when (val icon = item.icon) {
            is OverlayIcon.Picture -> DrawableImage(icon.drawable, Modifier.size(size).graphicsLayer { alpha = if (flies()) 0f else 1f })
            is OverlayIcon.Glyph -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon.res), null, Modifier.size(size * 0.75f), tint = content)
            }
        }
        Spacer(Modifier.width(row * ROW_PADDING))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, style = flatText((row.value * 0.33f).sp, FontWeight.SemiBold, content),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (item.text.isNotEmpty()) {
                Text(
                    item.text, style = flatText((row.value * 0.22f).sp, color = content.copy(alpha = 0.8f)),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.current) {
            Text(stringResource(R.string.open), style = flatText((row.value * 0.22f).sp, color = content.copy(alpha = 0.8f)))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(10.dp).background(content, CircleShape))
        }
    }
}

@Composable
private fun GuideCard(modifier: Modifier) {
    val pad = HomeOverlay.guidePad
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
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(28.dp)).background(Palette.tonal).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (pad.places.isNotEmpty()) {
                PadRing(pad.places, step.lit, Palette.onTonal, Palette.accent, Palette.onAccent, Modifier.size(72.dp))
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

@Composable
private fun guideText(step: GuideStep, pad: GuidePad) = when (step) {
    GuideStep.MOVE -> stringResource(R.string.guide_move)
    GuideStep.NEXT_MENU -> stringResource(R.string.guide_next_menu, pad.opener.orEmpty())
    GuideStep.CHANGE_MODE -> stringResource(R.string.guide_change_mode)
    GuideStep.GO_IN -> stringResource(R.string.guide_go_in)
    GuideStep.REOPEN -> stringResource(R.string.guide_reopen, pad.opener.orEmpty())
    GuideStep.GO_OUT -> stringResource(R.string.guide_go_out)
    GuideStep.TOUCH -> stringResource(R.string.guide_touch)
}

/** The mode just changed to, for a moment. */
@Composable
internal fun ModePill(note: ModeNote?) {
    val places = HomeOverlay.guidePad.places
    AnimatedContent(
        note,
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
                Modifier.clip(RoundedCornerShape(40.dp)).background(Palette.accent).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (places.isNotEmpty()) {
                    PadRing(places, emptySet(), Palette.onAccent, Palette.onAccent, Palette.accent, Modifier.size(72.dp))
                    Spacer(Modifier.width(MARGIN))
                }
                Column {
                    Text(shown.name, style = flatText(30.sp, FontWeight.SemiBold, Palette.onAccent), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sides = listOf(PadPlace.LEFT, PadPlace.MIDDLE, PadPlace.RIGHT).mapNotNull { shown.does[it] }
                    if (sides.isNotEmpty()) {
                        Text(sides.joinToString("  ·  "), style = flatText(16.sp, color = Palette.onAccent), maxLines = 1)
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        shown.modes.indices.forEach { i ->
                            val width by animateDpAsState(if (i == shown.index) 24.dp else 8.dp, overlayMotion.fastSpatialSpec(), label = "dot")
                            Box(Modifier.size(width, 8.dp).background(Palette.onAccent.copy(alpha = if (i == shown.index) 1f else 0.4f), CircleShape))
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}
