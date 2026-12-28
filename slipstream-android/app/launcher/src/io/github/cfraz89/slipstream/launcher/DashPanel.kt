package io.github.cfraz89.slipstream.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandIn
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toComposeRect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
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
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.WindowSizeClass.Companion.HEIGHT_DP_MEDIUM_LOWER_BOUND
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND
import androidx.window.core.layout.computeWindowSizeClass
import io.github.cfraz89.slipstream.DrawableImage
import io.github.cfraz89.slipstream.Loadable
import io.github.cfraz89.slipstream.Loaded
import io.github.cfraz89.slipstream.PadPicture
import io.github.cfraz89.slipstream.PlacePicture
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlin.math.abs

internal val dashMotion = MotionScheme.expressive()

private val MARGIN = 16.dp
private val ROW_MIN = 60.dp
private val ROW_MAX = 80.dp
/** Rows to a screen, between those sizes. */
private const val ROWS = 7
/** With the gap after it, of a row. */
private const val PITCH = 1.1f
private val LIST_MAX = 720.dp
/** A list and its preview, which is [PREVIEW] of the list's width. */
private val SPLIT_MAX = 1080.dp
private const val PREVIEW = 0.75f
/** Past the list's first and last rows. */
private val LIST_END = 12.dp

private val BAR_HEIGHT = 76.dp
private val BAR_WIDTH = 112.dp
/** With labels beside the icons, where they fit. */
private val BAR_HEIGHT_WIDE = 64.dp
private val CLOSE = 48.dp
private val CLOSE_INSET = 4.dp
private val CLOSE_LOGO = 38.dp
private val TAB_ICON = 26.dp
private val TAB_PILL_WIDTH = 64.dp
private val TAB_PILL_HEIGHT = 34.dp
private val TAB_LABEL_HEIGHT = 22.dp
private const val LABEL_MIN = 11f
private val HINT_ICON = 22.dp
private val HINT_TEXT = 15.sp
private val HINT_GAP = 20.dp
private val HINT_ROW_GAP = 12.dp

/** Where the menus' labels go. */
private enum class TabLook(val beside: Boolean, val size: Float, val gap: Dp, val inset: Dp) {
    UNDER(false, 16f, 0.dp, 0.dp),
    BESIDE(true, 16f, 6.dp, 2.dp),
    WIDE(true, 20f, 8.dp, 8.dp);

    companion object {
        fun of(side: Side, window: WindowSizeClass) = when {
            side.vertical -> if (window.isHeightAtLeastBreakpoint(HEIGHT_DP_MEDIUM_LOWER_BOUND)) UNDER else BESIDE
            window.isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND) -> WIDE
            else -> UNDER
        }
    }
}

/** Unshadowed: the dash is shaded already. */
@Composable
internal fun flatText(size: TextUnit, weight: FontWeight = FontWeight.Medium, color: Color = Palette.text) =
    hudText(size, weight, color).copy(shadow = null)

/** Runs [progress] from 0 to 1 as the dash opens, and back; [moving] until it settles. */
internal class Entry(val progress: () -> Float, val moving: () -> Boolean) {
    val alpha get() = progress().coerceIn(0f, 1f)
}

/** [entry]'s apps fly between the [taskbar] and [rows], where the list has their icons. */
private class Flight(val entry: Entry, val taskbar: Map<String, Rect>) {
    val rows = HashMap<String, Rect>()

    fun flies(app: String) = entry.moving() && app in taskbar
}

/** [PhoneDash] while it's open, over the phone remote. */
@Composable
fun PhoneDashPanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val entry = remember { Animatable(0f) }
    val open = PhoneDash.isOpen
    LaunchedEffect(open) {
        entry.animateTo(if (open) 1f else 0f, if (open) dashMotion.defaultSpatialSpec() else dashMotion.defaultEffectsSpec())
    }
    val showing by remember { derivedStateOf { PhoneDash.isOpen || entry.value > 0f } }
    if (!showing) return
    DisposableEffect(Unit) {
        val player = NowPlaying(context)
        PhoneDash.nowPlaying = player
        player.start()
        HomeDash.loadApps(context)
        onDispose {
            player.stop()
            if (PhoneDash.nowPlaying === player) PhoneDash.nowPlaying = null
        }
    }
    BackHandler(open) { PhoneDash.back() }
    val background = Palette.background
    CompositionLocalProvider(LocalDash provides PhoneDash) {
        BoxWithConstraints(Modifier.fillMaxSize().drawBehind { drawRect(background, alpha = entry.value.coerceIn(0f, 1f)) }.then(modifier)) {
            val side = if (maxWidth > maxHeight) Side.LEFT else Side.BOTTOM
            DashPanel(HomeBars.Dock(side, Color.Transparent.toArgb()), 0.dp, remember { Entry({ entry.value }, { entry.isRunning }) })
        }
    }
}

/** A section and the menu bar, below the status bar's [top]. */
@Composable
internal fun DashPanel(dock: HomeBars.Dock, top: Dp, entry: Entry) {
    val dash = LocalDash.current
    // Kept as it was while it closes.
    var place by remember { mutableStateOf(dash.place ?: DashState.Open().place) }
    dash.place?.let { place = it }
    var closable by remember { mutableStateOf(dash.covered) }
    if (dash.isOpen) closable = dash.covered
    val flight = remember(entry, dash) { Flight(entry, if (dash == HomeDash) HomeBars.taskbar else emptyMap()) }
    BoxWithConstraints(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { if (dash.covered) dash.close() },
    ) {
        val look = TabLook.of(dock.side, WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(maxWidth.value, maxHeight.value))
        val thickness = when {
            dock.side.vertical -> BAR_WIDTH
            look.beside -> BAR_HEIGHT_WIDE
            else -> BAR_HEIGHT
        }
        val ratio = maxWidth / maxHeight
        val clear = Modifier.absolutePadding(
            left = if (dock.side == Side.LEFT) thickness else 0.dp,
            top = if (dock.side == Side.TOP) top + thickness else top,
            right = if (dock.side == Side.RIGHT) thickness else 0.dp,
            bottom = if (dock.side == Side.BOTTOM) thickness else 0.dp,
        )
        val edge = when (dock.side) {
            Side.LEFT -> AbsoluteAlignment.CenterLeft
            Side.TOP -> Alignment.TopCenter
            Side.RIGHT -> AbsoluteAlignment.CenterRight
            Side.BOTTOM -> Alignment.BottomCenter
        }
        Column(
            clear.fillMaxSize().padding(horizontal = MARGIN),
            horizontalAlignment = if (dock.side.vertical) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            val hints = @Composable {
                HomeDash.pad?.takeIf { dash.keyed }
                    ?.let { Hints(it, place, closable, dock.side, Modifier.graphicsLayer { alpha = entry.alpha }) }
            }
            // Away from the menus.
            if (dock.side == Side.BOTTOM) hints()
            BoxWithConstraints(Modifier.weight(1f).widthIn(max = if (place.section == Section.SHORTCUTS) SPLIT_MAX else LIST_MAX)) {
                val row = (maxHeight / ROWS / PITCH).coerceIn(ROW_MIN, ROW_MAX)
                Sections(place, dock.side, row, ratio, flight)
            }
            if (dock.side != Side.BOTTOM) hints()
        }
        val along = if (dock.side.vertical) Modifier.fillMaxHeight().width(thickness) else Modifier.fillMaxWidth().height(thickness)
        MenuBar(dock, look, place, closable, entry, Modifier.align(edge).padding(top = top).then(along))
        if (place.section == Section.SHORTCUTS) FlyingIcons(flight)
    }
}

/** What [pad]'s buttons do at [place], with what opens the dash in a row above. */
@Composable
private fun Hints(pad: DashPad, place: Place, closable: Boolean, side: Side, modifier: Modifier) {
    val rows = DashHint.of(pad, place, LocalDash.current.keys().inside(place), closable)
        .partition { it.second == DashHint.HOME }.toList().filter { it.isNotEmpty() }
    val align = if (side.vertical) Alignment.Start else Alignment.CenterHorizontally
    Column(modifier.padding(vertical = HINT_ROW_GAP), Arrangement.spacedBy(HINT_ROW_GAP), align) {
        for (row in rows) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(HINT_GAP, align), verticalArrangement = Arrangement.spacedBy(HINT_ROW_GAP)) {
                for ((press, hint) in row) Hint(pad, press, hint)
            }
        }
    }
}

@Composable
private fun Hint(pad: DashPad, press: PadPress, hint: DashHint) {
    Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        PressPicture(pad, press)
        Text(stringResource(hint.title), style = flatText(HINT_TEXT, color = Palette.textSecondary), maxLines = 1, softWrap = false)
    }
}

/** [press] as a picture of its button, or its name off the pad. */
@Composable
private fun PressPicture(pad: DashPad, press: PadPress) {
    val style = flatText(HINT_TEXT, FontWeight.Bold)
    val place = press.place ?: return Text(press.title, style = style, maxLines = 1, softWrap = false)
    if (press.gesture == Gesture.HOLD) Text(stringResource(R.string.hint_hold), style = style, maxLines = 1)
    val colors = padColors(Palette.textSecondary.copy(alpha = 0.35f)).copy(middle = Color.Transparent, lit = Palette.text)
    PlacePicture(pad.illustration,pad.current.labels.keys, place, colors, Modifier.size(HINT_ICON).semantics { contentDescription = press.title })
    if (press.gesture == Gesture.TWICE) Text(stringResource(R.string.hint_twice), style = style, maxLines = 1)
}

/** Where the menu bar at [bar] grows from: the navbar, else past its edge. */
private fun HomeBars.Dock.origin(bar: Rect): Rect = navbar?.let { (if (it.flattened.value) it.flat else null) ?: it.rect }?.toComposeRect()
    ?: when (side) {
        Side.LEFT -> bar.translate(-bar.width, 0f)
        Side.TOP -> bar.translate(0f, -bar.bottom)
        Side.RIGHT -> bar.translate(bar.width, 0f)
        Side.BOTTOM -> bar.translate(0f, bar.height)
    }

/** Its background reaches the display's edges. */
@Composable
private fun MenuBar(dock: HomeBars.Dock, look: TabLook, place: Place, closable: Boolean, entry: Entry, modifier: Modifier) {
    var bar by remember { mutableStateOf(Rect.Zero) }
    Box(
        modifier.onPlaced { bar = Rect(it.positionInRoot(), it.size.toSize()) }
            .drawBehind {
                val at = lerp(dock.origin(bar), bar, entry.alpha).translate(-bar.topLeft)
                val corner = lerp(dock.navbar?.corner ?: 0f, 0f, entry.alpha)
                drawRoundRect(Color(dock.tint), at.topLeft, at.size, CornerRadius(corner), alpha = entry.alpha)
            }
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
                Tabs(place, vertical = true,look, Modifier.weight(1f))
            }
        } else {
            Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Close(closable)
                Tabs(place, vertical = false,look, Modifier.weight(1f))
            }
        }
    }
}

/** The navbar's dash button, held in. For touch; the device's buttons close it by going out. */
@Composable
private fun Close(on: Boolean) {
    val dash = LocalDash.current
    AnimatedVisibility(
        on,
        enter = expandIn(dashMotion.defaultSpatialSpec()) + fadeIn(dashMotion.defaultEffectsSpec()) +
            scaleIn(dashMotion.defaultSpatialSpec(), 0.6f),
        exit = shrinkOut(dashMotion.fastSpatialSpec()) + fadeOut(dashMotion.fastEffectsSpec()) +
            scaleOut(dashMotion.fastSpatialSpec(), 0.6f),
    ) {
        Box(
            Modifier.padding(CLOSE_INSET).size(CLOSE).tappable(CircleShape) { dash.close() }.background(Palette.tonal),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(UiR.drawable.ic_sl_app), stringResource(R.string.close), Modifier.size(CLOSE_LOGO), tint = Color.Unspecified)
        }
    }
}

/** The menus, one pill sliding between them, highlighted while the device's buttons move it. */
@Composable
private fun Tabs(place: Place, vertical: Boolean, look: TabLook, modifier: Modifier) {
    val menus = Section.entries
    val section = place.section
    val pill = highlight(place is Place.OnMenu, Palette.tonal, Palette.onTonal)
    val at by animateFloatAsState(section.ordinal.toFloat(),dashMotion.defaultSpatialSpec(), label = "menu")
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = if (vertical) maxWidth else maxWidth / menus.size
        val label = labelSize(menus, look.size, if (look.beside) width - TAB_ICON - look.gap * 4 else width - 4.dp)
        val share = 1f / menus.size
        TabFrame(
            look,
            (if (vertical) Modifier.fillMaxHeight(share) else Modifier.fillMaxWidth(share)).graphicsLayer {
                if (vertical) translationY = size.height * at else translationX = size.width * at
            },
        ) { Box(Modifier.fillMaxSize().background(pill.fill, CircleShape)) }
        if (vertical) {
            Column { for (menu in menus) Tab(menu, menu == section, look, pill.content, label, Modifier.weight(1f)) }
        } else {
            Row { for (menu in menus) Tab(menu, menu == section, look, pill.content, label, Modifier.weight(1f)) }
        }
    }
}

/** A menu's cell, or the pill's. */
@Composable
private fun TabFrame(look: TabLook, modifier: Modifier, label: @Composable () -> Unit = {}, pill: @Composable BoxScope.() -> Unit) {
    if (look.beside) {
        Box(modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = look.inset), Alignment.Center, content = pill)
        return
    }
    Column(modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.size(TAB_PILL_WIDTH, TAB_PILL_HEIGHT), Alignment.Center, content = pill)
        Box(Modifier.height(TAB_LABEL_HEIGHT), Alignment.Center) { label() }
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

/** [onPill]: its colour on the pill, which is behind a label only beside its icon. */
@Composable
private fun Tab(menu: Section, on: Boolean, look: TabLook, onPill: Color, labelSize: TextUnit, modifier: Modifier) {
    val dash = LocalDash.current
    val title = stringResource(menu.title)
    val tint by animateColorAsState(if (on) onPill else Palette.textSecondary, dashMotion.defaultEffectsSpec(), label = "tint")
    val labelTint = if (on && !look.beside) Palette.onTonal else tint
    val scale by animateFloatAsState(if (on) 1.12f else 1f, dashMotion.fastSpatialSpec(), label = "icon")
    val waiting = menu == Section.NOTIFICATIONS && Notifications.groups.isNotEmpty()
    val icon = @Composable {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(menu.icon), null, Modifier.size(TAB_ICON).graphicsLayer { scaleX = scale; scaleY = scale }, tint = tint)
            if (waiting) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(if (on) tint else Palette.accent, CircleShape))
        }
    }
    val label = @Composable {
        Text(title, style = flatText(labelSize, FontWeight.SemiBold, labelTint), maxLines = 1, softWrap = false)
    }
    Box(
        modifier.semantics { selected = on; role = Role.Tab }.tappable(CircleShape) { dash.touch(menu) },
    ) {
        TabFrame(look, Modifier, label) {
            if (look.beside) {
                Row(horizontalArrangement = Arrangement.spacedBy(look.gap), verticalAlignment = Alignment.CenterVertically) {
                    icon()
                    label()
                }
            } else {
                icon()
            }
        }
    }
}

/** The taskbar's icons on their way to their rows, over everything. */
@Composable
private fun FlyingIcons(flight: Flight) {
    for (app in HomeDash.apps) {
        DrawableImage(
            app.icon,
            Modifier.size(ROW_MAX * ROW_ICON).graphicsLayer {
                // Read first to run each frame: neither place is observed.
                val progress = flight.entry.progress()
                val from = flight.taskbar[app.entry]
                val to = flight.rows[app.entry]
                if (from == null || to == null || !flight.flies(app.entry)) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val at = lerp(from, to, progress)
                transformOrigin = TransformOrigin(0f, 0f)
                translationX = at.left
                translationY = at.top
                scaleX = at.width / size.width
                scaleY = at.height / size.height
            },
        )
    }
}

/** A section, or the [page] of an item in it. */
private data class Shown(val section: Section, val page: String? = null) {
    val start get() = if (page == null) Place.Start(section) else Place.Within(section, page)
}

private fun Place.shown() = Shown(
    section, (this as? Place.Within)?.item?.takeIf { item -> QuickSetting.entries.any { it.page && it.name == item } },
)

/** [place]'s section, sliding the way the menu bar's pill goes; a page comes forward over it. */
@Composable
private fun Sections(place: Place, side: Side, row: Dp, ratio: Float, flight: Flight) {
    val dash = LocalDash.current
    AnimatedContent(
        place.shown(),
        Modifier.fillMaxSize(),
        transitionSpec = {
            if (targetState.section == initialState.section) {
                val (from, to) = if (targetState.page != null) 0.85f to 1.1f else 1.1f to 0.85f
                return@AnimatedContent (scaleIn(dashMotion.defaultSpatialSpec(), from) + fadeIn(dashMotion.defaultEffectsSpec())) togetherWith
                    (scaleOut(dashMotion.defaultSpatialSpec(), to) + fadeOut(dashMotion.fastEffectsSpec()))
            }
            // Wrapping round carries on the same way.
            val step = targetState.section.ordinal - initialState.section.ordinal
            val on = if (abs(step) == Section.entries.lastIndex) step < 0 else step > 0
            val way = if (on) 1 else -1
            fun away(by: Int, width: Int, height: Int) = if (side.vertical) IntOffset(0, by * height / 3) else IntOffset(by * width / 3, 0)
            (slideIn(dashMotion.defaultSpatialSpec()) { away(way, it.width, it.height) } + fadeIn(dashMotion.defaultEffectsSpec())) togetherWith
                (slideOut(dashMotion.defaultSpatialSpec()) { away(-way, it.width, it.height) } + fadeOut(dashMotion.fastEffectsSpec()))
        },
        label = "section",
    ) { shown ->
        val section = shown.section
        val apps = HomeDash.allApps
        val at = if (place.shown() == shown) place else shown.start
        val items by remember(shown, (at as? Place.Within)?.item) { derivedStateOf { dash.shown(at) } }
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
            else -> {
                val chosen = if (dash.keyed) {
                    val on = dash.keys().highlighted(at)
                    items.indexOfFirst { it.key.name == on }.coerceAtLeast(0)
                } else {
                    null
                }
                val app = chosen?.let(items::getOrNull).takeIf { section == Section.SHORTCUTS }
                Row(Modifier.fillMaxSize(), Arrangement.spacedBy(MARGIN), Alignment.CenterVertically) {
                    SectionItems(section, chosen, at !is Place.OnMenu, items, row, flight, Modifier.weight(1f))
                    if (app != null) {
                        val shown = Modifier.weight(PREVIEW).fillMaxHeight().padding(vertical = LIST_END).graphicsLayer { alpha = flight.entry.alpha }
                        AppPreview(app, ratio, shown) { dash.touch(section, app) }
                    }
                }
            }
        }
    }
}

/** [chosen], if any, is kept in view, and highlighted while [focused]. */
@Composable
private fun SectionItems(
    section: Section, chosen: Int?, focused: Boolean, items: List<DashItem>, row: Dp, flight: Flight, modifier: Modifier,
) {
    val dash = LocalDash.current
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val centre = with(LocalDensity.current) { ((maxHeight - row) / 2).roundToPx() }
        val list = if (chosen == null) rememberLazyListState() else rememberLazyListState(chosen, -centre)
        if (chosen != null) LaunchedEffect(chosen, items.getOrNull(chosen)?.look) { list.centre(chosen) }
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
                    ItemView(item, focused && index == chosen, row, flight.entry, { flies && flight.flies(item.key.name) }) {
                        dash.touch(section, it)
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
        off()?.let { animateScrollBy(it, dashMotion.defaultSpatialSpec()) }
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

/** The mode just changed to, for a moment. */
@Composable
internal fun ModePill(mode: DashMode?) {
    AnimatedContent(
        mode,
        Modifier.fillMaxSize(),
        transitionSpec = {
            (scaleIn(dashMotion.defaultSpatialSpec(), 0.7f) + fadeIn(dashMotion.fastEffectsSpec())) togetherWith
                (scaleOut(dashMotion.fastSpatialSpec(), 0.85f) + fadeOut(dashMotion.fastEffectsSpec()))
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
                HomeDash.pad?.let { PadPicture(it.illustration,shown.labels.keys, shown.moves, colors, Modifier.size(84.dp)) }
                Column {
                    Text(shown.name, style = flatText(30.sp, FontWeight.SemiBold, Palette.onAccent), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    shown.opener?.let { Text(stringResource(R.string.mode_opener, it.title), style = flatText(19.sp, color = Palette.onAccent), maxLines = 1) }
                }
            }
        }
    }
}
