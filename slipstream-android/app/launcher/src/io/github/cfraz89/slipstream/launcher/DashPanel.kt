@file:OptIn(ExperimentalSharedTransitionApi::class)

package io.github.cfraz89.slipstream.launcher

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
import androidx.compose.ui.zIndex
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND
import androidx.window.core.layout.computeWindowSizeClass
import io.github.cfraz89.slipstream.DrawableImage
import io.github.cfraz89.slipstream.Loadable
import io.github.cfraz89.slipstream.Loaded
import io.github.cfraz89.slipstream.PlacesGlyph
import io.github.cfraz89.slipstream.text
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
private val TAB_FRAME = 52.dp
private val LABELLED_HEIGHT = 56.dp
private val TAB_TOUCH = 48.dp
/** With no labels. */
private val RAIL_WIDTH = 80.dp
private val RAIL_ICON = 30.dp
private const val LABEL_MIN = 11f
private val HEADING_ABOVE = 20.dp
private val BAR_END = 4.dp
private val BASIC_ICON = 30.dp
private val BASIC_TEXT = 20.sp

/** Where the menus' labels go. */
private enum class TabLook(val beside: Boolean, val size: Float, val gap: Dp) {
    HIDDEN(false, 16f, 0.dp),
    UNDER(false, 16f, 0.dp),
    WIDE(true, 20f, 4.dp);

    companion object {
        fun of(side: Side, orientations: NavigationOrientations, window: WindowSizeClass, railHeight: Dp) = when {
            orientations == NavigationOrientations.VERTICAL -> HIDDEN
            side.vertical -> if (railHeight >= LABELLED_HEIGHT * Section.entries.size) UNDER else HIDDEN
            window.isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND) -> WIDE
            else -> UNDER
        }
    }
}

/** Unshadowed: the dash is shaded already. */
@Composable
internal fun flatText(size: TextUnit, weight: FontWeight = FontWeight.Medium, color: Color = Palette.text) =
    hudText(size, weight, color).copy(shadow = null)

/** Runs [progress] from 0 to 1 as the dash opens, and back, its icons flying between [navbar]'s places and [dash]'s. */
internal class Entry(private val navbar: Map<String, Rect> = emptyMap(), val progress: () -> Float) {
    val alpha get() = progress().coerceIn(0f, 1f)

    /** Where the close button and the list have [HomeBars.icons]; null once that's gone. */
    val dash = HashMap<String, () -> Rect?>()

    val shared get() = navbar.keys.filterTo(HashSet()) { dash[it]?.invoke() != null }

    /** Those the dash draws between the two. */
    var flying by mutableStateOf(emptySet<String>())

    fun flies(icon: String) = icon in flying

    fun path(icon: String) = if (flies(icon)) navbar[icon] to dash[icon]?.invoke() else null to null
}

/** [PhoneDash] while it's open, over the phone remote. */
@Composable
fun PhoneDashPanel(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val entry = remember { Animatable(0f) }
    val open = PhoneDash.isOpen
    LaunchedEffect(open) {
        entry.animateTo(if (open) 1f else 0f, dashMotion.defaultSpatialSpec())
    }
    val showing by remember { derivedStateOf { PhoneDash.isOpen || entry.isRunning } }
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
        Box(Modifier.fillMaxSize().drawBehind { drawRect(background, alpha = entry.value.coerceIn(0f, 1f)) }.then(modifier)) {
            DashPanel(HomeBars.Dock(Side.BOTTOM, HomeBars.Tint(0, 0)), 0.dp, remember { Entry { entry.value } }, closable = true)
        }
    }
}

/** A section and the menu bar, below the status bar's [top]. [closable]: it's over something. */
@Composable
internal fun DashPanel(dock: HomeBars.Dock, top: Dp, entry: Entry, closable: Boolean) {
    val orientations = HomeDash.pad?.current?.navigationOrientations?.takeIf { LocalDash.current.keyed } ?: NavigationOrientations.NONE
    SharedTransitionLayout(Modifier.fillMaxSize()) { DashPanel(this, dock, orientations, top, entry, closable) }
}

@Composable
private fun DashPanel(
    shared: SharedTransitionScope, navbarDock: HomeBars.Dock, orientations: NavigationOrientations, top: Dp, entry: Entry, closable: Boolean,
) {
    val dash = LocalDash.current
    // Kept as it was while it closes.
    var place by remember { mutableStateOf(dash.place ?: dash.start) }
    dash.place?.let { place = it }
    val onMenu = dash.keyed && place is Place.OnMenu
    val presence = animateFloatAsState(if (onMenu) 0f else 1f, dashMotion.defaultEffectsSpec(), label = "presence")
    val chosen = MaterialTheme.colorScheme.run {
        highlight(onMenu, Palette.tab, Palette.onAccent, tertiary, onTertiary)
    }
    val pill = rememberPill(shared, chosen.fill, onBar = !onMenu)
    val onOutside = { if (closable) dash.close() }
    val touches = if (dash.keyed) Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, PointerEventPass.Initial)
            HomeDash.byTouch = true
        }
    } else Modifier
    BoxWithConstraints(Modifier.fillMaxSize().then(touches).clickable(remember { MutableInteractionSource() }, null, onClick = onOutside)) {
        val side = orientations.side(navbarDock.side, landscape = maxWidth > maxHeight)
        val dock = HomeBars.Dock(side, navbarDock.tint, navbarDock.navbar)
        val menuStart = BAR_END + if (closable) CLOSE + CLOSE_INSET * 2 else 0.dp
        val railHeight = maxHeight - top - menuStart - BAR_END
        val window = WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(maxWidth.value, maxHeight.value)
        val look = TabLook.of(side, orientations, window, railHeight)
        val thickness = when {
            look == TabLook.HIDDEN -> RAIL_WIDTH
            side.vertical -> BAR_WIDTH
            look.beside -> BAR_HEIGHT_WIDE
            else -> BAR_HEIGHT
        }
        val ratio = maxWidth / maxHeight
        val clear = Modifier.absolutePadding(
            left = if (side == Side.LEFT) thickness else 0.dp,
            top = if (side == Side.TOP) top + thickness else top,
            right = if (side == Side.RIGHT) thickness else 0.dp,
            bottom = if (side == Side.BOTTOM) thickness else 0.dp,
        )
        val edge = when (side) {
            Side.LEFT -> AbsoluteAlignment.CenterLeft
            Side.TOP -> Alignment.TopCenter
            Side.RIGHT -> AbsoluteAlignment.CenterRight
            Side.BOTTOM -> Alignment.BottomCenter
        }
        val along = if (side.vertical) Modifier.fillMaxHeight().width(thickness) else Modifier.fillMaxWidth().height(thickness)
        val basics = @Composable { inMiddle: Boolean ->
            if (dash.keyed) Basics(Modifier.sharedIn(shared, "basics", inMiddle == onMenu).graphicsLayer { alpha = entry.alpha })
        }
        Column(
            clear.fillMaxSize().padding(horizontal = MARGIN),
            horizontalAlignment = if (side.vertical) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            // By the menus.
            if (side == Side.TOP) basics(false)
            BoxWithConstraints(
                Modifier.weight(1f).widthIn(max = if (place.section == Section.SHORTCUTS) SPLIT_MAX else LIST_MAX)
                    .graphicsLayer { alpha = presence.value }.then(if (onMenu) Modifier.clearAndSetSemantics {} else Modifier),
            ) {
                val row = (maxHeight / ROWS / PITCH).coerceIn(ROW_MIN, ROW_MAX)
                Sections(place, side, row, ratio, entry)
            }
            if (side != Side.TOP) basics(false)
        }
        AnimatedContent(
            onMenu, Modifier.fillMaxSize().padding(top = top),
            transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
            label = "menus",
        ) { inMiddle ->
            val menus = SharedMenus(shared, this, inMiddle == onMenu, look != TabLook.HIDDEN, pill, chosen.content)
            if (inMiddle) {
                MiddleMenu(place.section, dock, entry, menus, onOutside) { basics(true) }
            } else {
                Box(Modifier.fillMaxSize()) { MenuBar(dock, look, place.section, menuStart, entry, menus, Modifier.align(edge).then(along)) }
            }
        }
        if (closable) {
            Box(Modifier.align(edge).padding(top = top).then(along).padding(BAR_END), if (side.vertical) Alignment.TopCenter else Alignment.CenterStart) {
                Close(entry)
            }
        }
        for (app in HomeDash.apps) DrawableImage(app.icon, Modifier.size(ROW_MAX * ROW_ICON).flying(entry, app.entry) { presence.value })
        DashIcon(Modifier.size(CLOSE_LOGO).flying(entry, HomeBars.DASH) { 1f })
    }
}

/** How to use the dash, for a rider new to the mode. */
@Composable
private fun Basics(modifier: Modifier) {
    val pad = HomeDash.pad
    AnimatedVisibility(
        pad?.isNew == true && !HomeDash.byTouch, modifier,
        enter = expandVertically(dashMotion.defaultSpatialSpec()) + fadeIn(dashMotion.defaultEffectsSpec()),
        exit = shrinkVertically(dashMotion.defaultSpatialSpec()) + fadeOut(dashMotion.fastEffectsSpec()),
    ) {
        val mode = pad?.current ?: return@AnimatedVisibility
        FlowRow(
            Modifier.padding(vertical = 12.dp),
            Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            for (hint in mode.basics) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hint.places.isNotEmpty()) PlacesGlyph(mode.labels.keys, hint.places, Palette.text, Modifier.size(BASIC_ICON))
                val title = stringResource(hint.basic.title)
                Text(hint.how?.let { stringResource(R.string.basic_how, it.text(), title) } ?: title, style = flatText(BASIC_TEXT), maxLines = 1)
            }
        }
    }
}

/** Where the menu bar at [bar] grows from: the navbar, else past its edge. */
private fun HomeBars.Dock.origin(bar: Rect): Rect = navbar?.let { (if (it.flattened.value) it.flat else null) ?: it.rect }?.toComposeRect()
    ?: when (side) {
        Side.LEFT -> bar.translate(-bar.width, 0f)
        Side.TOP -> bar.translate(0f, -bar.bottom)
        Side.RIGHT -> bar.translate(bar.width, 0f)
        Side.BOTTOM -> bar.translate(0f, bar.height)
    }

/** The menus' background, growing from the navbar as the dash opens. */
@Composable
internal fun Modifier.backdrop(dock: HomeBars.Dock, corner: () -> Dp, entry: Entry): Modifier {
    var place by remember { mutableStateOf(Rect.Zero) }
    val tint = Color(dock.tint.of(LocalDark.current))
    val edge = Palette.tonal.copy(alpha = 0.86f)
    val base = Palette.background.copy(alpha = 0.94f)
    val brush = remember(edge, base, tint, dock.side) {
        val stops = listOf(edge, androidx.compose.ui.graphics.lerp(base, tint, 0.25f), base)
        if (dock.side.vertical) Brush.verticalGradient(stops) else Brush.horizontalGradient(stops)
    }
    return onPlaced { place = Rect(it.positionInRoot(), it.size.toSize()) }.drawBehind {
        val at = lerp(dock.origin(place).translate(-place.topLeft), Rect(Offset.Zero, size), entry.alpha)
        val rounded = lerp(dock.navbar?.corner ?: 0f, corner().toPx(), entry.alpha)
        drawRoundRect(brush, at.topLeft, at.size, CornerRadius(rounded), alpha = entry.alpha)
    }
}

private fun Modifier.edgeLight(side: Side, color: Color) = drawWithCache {
    val start = when (side) {
        Side.LEFT, Side.TOP -> Offset.Zero
        Side.RIGHT -> Offset(size.width, 0f)
        Side.BOTTOM -> Offset(0f, size.height)
    }
    val end = Offset(size.width, size.height) - start
    val radius = size.maxDimension * 0.48f
    fun light(at: Offset) = Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), at, radius)
    val first = light(start)
    val last = light(end)
    onDrawBehind {
        drawRect(first, alpha = 0.2f)
        drawRect(last, alpha = 0.12f)
    }
}

/** Its background reaches the display's edges. */
@Composable
private fun MenuBar(dock: HomeBars.Dock, look: TabLook, section: Section, start: Dp, entry: Entry, menus: SharedMenus, modifier: Modifier) {
    // Between its buttons it takes no touches for what's behind.
    Box(modifier.clickable(remember { MutableInteractionSource() }, null) {}) {
        menus.Backdrop(dock, 0.dp, entry, Modifier.matchParentSize())
        val clear = if (dock.side.vertical) PaddingValues(top = start, bottom = BAR_END) else PaddingValues(start = start, end = BAR_END)
        Tabs(
            section, dock.side.vertical, look, menus,
            Modifier.graphicsLayer {
                val scale = lerp(0.9f, 1f, entry.progress())
                scaleX = scale
                scaleY = scale
                alpha = entry.alpha
            }.edgeLight(dock.side, Palette.accent).padding(clear),
        )
    }
}

/** The navbar's dash button, held in. For touch; the device's buttons close it by going out. */
@Composable
private fun Close(entry: Entry) {
    val dash = LocalDash.current
    val title = stringResource(R.string.close)
    Box(
        Modifier.padding(CLOSE_INSET).size(CLOSE).graphicsLayer { alpha = entry.alpha }.tappable(CircleShape) { dash.close() }.background(Palette.tonal),
        contentAlignment = Alignment.Center,
    ) {
        DashIcon(
            Modifier.size(CLOSE_LOGO)
                .onGloballyPositioned { at -> entry.dash[HomeBars.DASH] = { if (at.isAttached) Rect(at.positionInRoot(), at.size.toSize()) else null } }
                .graphicsLayer { alpha = if (entry.flies(HomeBars.DASH)) 0f else 1f }.semantics { contentDescription = title },
        )
    }
}

/** The menus, one pill sliding between them. */
@Composable
private fun Tabs(section: Section, vertical: Boolean, look: TabLook, menus: SharedMenus, modifier: Modifier) {
    val all = Section.entries
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = if (vertical) maxWidth else maxWidth / all.size
        val label = labelSize(all, look.size, if (look.beside) width - TAB_FRAME - look.gap - 8.dp else width - 4.dp)
        // The pill comes from another tab under that one's icon.
        fun Modifier.under(menu: Section) = zIndex(if (menu == section) -1f else 0f)
        if (vertical) {
            val scrolls = maxHeight < TAB_TOUCH * all.size
            Column(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier) {
                for (menu in all) {
                    val cell = Modifier.under(menu)
                    Tab(menu, menu == section, look, label, menus, if (scrolls) cell.height(TAB_TOUCH) else cell.weight(1f))
                }
            }
        } else {
            Row { for (menu in all) Tab(menu, menu == section, look, label, menus, Modifier.under(menu).weight(1f)) }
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
private fun Tab(menu: Section, on: Boolean, look: TabLook, labelSize: TextUnit, menus: SharedMenus, modifier: Modifier) = with(menus) {
    val dash = LocalDash.current
    val title = stringResource(menu.title)
    val tint by animateColorAsState(if (on) onPill else Palette.textSecondary, dashMotion.defaultEffectsSpec(), label = "tint")
    val named = look != TabLook.HIDDEN
    val icon = @Composable { frame: Modifier ->
        Box(frame, contentAlignment = Alignment.Center) {
            Pill(on, Modifier.matchParentSize())
            MenuIcon(
                menu, tint, if (on) tint else Palette.accent,
                Modifier.icon(menu).size(if (named) TAB_ICON else RAIL_ICON)
                    .then(if (named) Modifier else Modifier.semantics { contentDescription = title }),
            )
        }
    }
    val label = @Composable {
        val ink by animateColorAsState(if (on) Palette.accent else Palette.textSecondary, dashMotion.defaultEffectsSpec(), label = "label")
        Text(title, Modifier.label(menu), style = flatText(labelSize, FontWeight.SemiBold, ink), maxLines = 1, softWrap = false)
    }
    Tappable(on, { dash.touch(menu) }, modifier) {
        if (look.beside) {
            Row(Modifier.fillMaxSize(), Arrangement.spacedBy(look.gap, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                icon(Modifier.size(TAB_FRAME))
                label()
            }
        } else {
            Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                icon(Modifier.weight(1f, fill = false).size(TAB_FRAME))
                if (named) label()
            }
        }
    }
}

/** On [icon]'s path, from the root's corner, to where it has the alpha [landed]; unseen but while it flies. */
private fun Modifier.flying(entry: Entry, icon: String, landed: () -> Float) = graphicsLayer {
    // Read first to run each frame: the places aren't observed.
    val progress = entry.progress()
    val (from, to) = entry.path(icon)
    if (from == null || to == null) {
        alpha = 0f
        return@graphicsLayer
    }
    val at = lerp(from, to, progress)
    alpha = lerp(1f, landed(), entry.alpha)
    transformOrigin = TransformOrigin(0f, 0f)
    translationX = at.left
    translationY = at.top
    scaleX = at.width / size.width
    scaleY = at.height / size.height
}

/** A section, or the [page] of an item in it. */
private data class Shown(val section: Section, val page: String? = null) {
    val start get() = if (page == null) Place.Start(section) else Place.Within(section, page)
}

private fun Place.shown() = Shown(section, (this as? Place.Within)?.item)

/** [place]'s section, sliding the way the menu bar's pill goes; a page comes forward over it. */
@Composable
private fun Sections(place: Place, side: Side, row: Dp, ratio: Float, entry: Entry) {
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
        val items by remember(shown) { derivedStateOf { dash.shown(at) } }
        val whole = Modifier.fillMaxSize().graphicsLayer { alpha = entry.alpha }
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
                    SectionItems(section, chosen, at !is Place.OnMenu, items, row, entry, Modifier.weight(1f))
                    if (app != null) {
                        val shown = Modifier.weight(PREVIEW).fillMaxHeight().padding(vertical = LIST_END).graphicsLayer { alpha = entry.alpha }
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
    section: Section, chosen: Int?, focused: Boolean, items: List<DashItem>, row: Dp, entry: Entry, modifier: Modifier,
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
                val name = item.key.name
                val flies = section == Section.SHORTCUTS
                val above = if (index == 0) 0.dp else if (item.heading != null) HEADING_ABOVE else item.look.gap(row)
                val placed = if (!flies) Modifier else with(LocalDensity.current) {
                    val height = row.toPx()
                    val icon = Rect(Offset(height * ROW_PADDING, height * (1 - ROW_ICON) / 2), Size(height * ROW_ICON, height * ROW_ICON))
                    Modifier.iconPlaced(icon) { entry.dash[name] = it }
                }
                Column(Modifier.animateItem().padding(top = above).then(placed)) {
                    item.heading?.let { HeadingText(it, row, Modifier.graphicsLayer { alpha = entry.alpha }) }
                    ItemView(item, focused && index == chosen, row, entry, { flies && entry.flies(name) }) {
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

/** Tells [onPlaced] where its [icon] is from the root, null once it's gone. */
private fun Modifier.iconPlaced(icon: Rect, onPlaced: (() -> Rect?) -> Unit) = onGloballyPositioned { at ->
    onPlaced { if (at.isAttached) icon.translate(at.positionInRoot()) else null }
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

internal val PILL_HEIGHT = 132.dp

/** Names [HomeDash.mode] over the phone remote too. */
@Composable
fun PhoneModePill(modifier: Modifier = Modifier) {
    val mode = HomeDash.mode
    LaunchedEffect(mode) { mode?.let { HomeDash.expire(it) } }
    Box(modifier.fillMaxWidth().height(PILL_HEIGHT)) { ModePill(mode) }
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
                ModeGlyph(shown, Palette.onAccent, Modifier.size(64.dp))
                Column {
                    Text(shown.name.text(), style = flatText(30.sp, FontWeight.SemiBold, Palette.onAccent), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    shown.opener?.let { Text(stringResource(R.string.mode_opener, it.title.text()), style = flatText(19.sp, color = Palette.onAccent), maxLines = 1) }
                }
            }
        }
    }
}
