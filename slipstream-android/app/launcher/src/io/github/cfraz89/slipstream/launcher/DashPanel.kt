@file:OptIn(ExperimentalSharedTransitionApi::class)

package io.github.cfraz89.slipstream.launcher

import android.os.SystemClock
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
import androidx.compose.animation.core.FiniteAnimationSpec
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toComposeRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.MotionDurationScale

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
/** A mode's drawing, of its list's width. */
private const val MODE_SHARE = 1.4f
/** Past the list's first and last rows. */
private val LIST_END = 12.dp

private val BAR_HEIGHT = 76.dp
private val BAR_WIDTH = 112.dp
/** With labels beside the icons, where they fit. */
private val BAR_HEIGHT_WIDE = 64.dp
private val CLOSE = 48.dp
private val CLOSE_INSET = 4.dp
private val CLOSE_LOGO = 40.dp
private val CLOSE_GAP = 12.dp
private val TAB_ICON = 26.dp
private val TAB_FRAME = 52.dp
private val LABELLED_HEIGHT = 72.dp
private val TAB_TOUCH = 48.dp
/** With [TabLook.CHOSEN]. */
private val RAIL_WIDTH = 80.dp
/** Of its frame. */
private const val RAIL_ICON = 0.58f
private const val LABEL_MIN = 11f
private val HEADING_ABOVE = 20.dp
private val BAR_END = 4.dp
private val BASIC_ICON = 30.dp
private val BASIC_TEXT = 20.sp
/** Room needed beside the menus for the basics in a column. */
private val BASICS_WIDTH = 120.dp
private val FADE = 32.dp
private const val BASICS_AFTER_MS = 10_000L
private const val STAGGER_MS = 67L
/** As many as a small display has rows. */
private const val TURNS = 6
internal const val ITEM_FROM = 0.8f
private const val BASIC_FROM = 0.85f
private val BASIC_TRAVEL = 28.dp

/** Where the menus' labels go. */
private enum class TabLook(val beside: Boolean, val size: Float, val gap: Dp) {
    /** Only the chosen menu has one. */
    CHOSEN(false, 14f, 0.dp),
    UNDER(false, 16f, 0.dp),
    WIDE(true, 20f, 4.dp);

    companion object {
        fun of(side: Side, orientations: NavigationOrientations, landscape: Boolean, window: WindowSizeClass, railHeight: Dp) = when {
            orientations == NavigationOrientations.VERTICAL && !landscape -> CHOSEN
            side.vertical -> if (railHeight >= LABELLED_HEIGHT * Section.entries.size) UNDER else CHOSEN
            window.isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND) -> WIDE
            else -> UNDER
        }
    }
}

/** Unshadowed: the dash is shaded already. */
@Composable
internal fun flatText(size: TextUnit, weight: FontWeight = FontWeight.Medium, color: Color = Palette.text) =
    hudText(size, weight, color).copy(shadow = null)

/** [LEAVING] is for going all at once, which [FAST] shows in three frames. */
private enum class Pace(val place: FiniteAnimationSpec<Float>, val fade: FiniteAnimationSpec<Float>) {
    FAST(dashMotion.fastSpatialSpec(), dashMotion.fastEffectsSpec()),
    LEAVING(dashMotion.defaultSpatialSpec(), dashMotion.slowEffectsSpec()),
}

/** Things coming and going one after another. [open]: they start in. */
private class Turns(open: Boolean = false) {
    private val places = List(TURNS) { Animatable(if (open) 1f else 0f) }
    private val fades = List(TURNS) { Animatable(if (open) 1f else 0f) }

    val isRunning get() = (places + fades).any { it.isRunning }

    /** From 0, springing past 1. */
    fun place(turn: Int) = places[turn.coerceIn(places.indices)].value

    fun alpha(turn: Int) = fades[turn.coerceIn(fades.indices)].value.coerceIn(0f, 1f)

    /** [after]: how many go before each. */
    suspend fun openTo(open: Boolean, pace: Pace = Pace.FAST, after: (Int) -> Int) = coroutineScope {
        val to = if (open) 1f else 0f
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        repeat(TURNS) { turn ->
            launch {
                delay((after(turn) * STAGGER_MS * scale).toLong())
                launch { places[turn].animateTo(to, pace.place) }
                fades[turn].animateTo(to, pace.fade)
            }
        }
    }

    suspend fun reset() = (places + fades).forEach { it.snapTo(0f) }
}

/** Takes the dash in and out, its icons flying between [navbar]'s places and [dash]'s. [open]: it starts in. */
internal class Entry(private val navbar: Map<String, Rect> = emptyMap(), open: Boolean = false) {
    private val place = Animatable(if (open) 1f else 0f)
    private val fade = Animatable(if (open) 1f else 0f)
    private val items = Turns(open)

    /** Of what moves, springing past 1. */
    val progress get() = place.value
    val alpha get() = fade.value.coerceIn(0f, 1f)
    val isRunning get() = place.isRunning || fade.isRunning || items.isRunning

    /** Items take turns coming in, and go together. */
    suspend fun openTo(open: Boolean) = coroutineScope {
        val to = if (open) 1f else 0f
        val pace = if (open) Pace.FAST else Pace.LEAVING
        launch { place.animateTo(to, pace.place) }
        launch { fade.animateTo(to, pace.fade) }
        items.openTo(open, pace) { if (open) it else 0 }
    }

    suspend fun reset() {
        place.snapTo(0f)
        fade.snapTo(0f)
        items.reset()
    }

    /** Grows and fades in place at its [turn]. */
    fun enters(turn: () -> Int) = Modifier.graphicsLayer {
        val at = turn()
        val scale = lerp(ITEM_FROM, 1f, items.place(at))
        alpha = items.alpha(at)
        scaleX = scale
        scaleY = scale
    }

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
    val entry = remember { Entry() }
    val open = PhoneDash.isOpen
    LaunchedEffect(open) {
        entry.openTo(open)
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
        Box(Modifier.fillMaxSize().drawBehind { drawRect(background, alpha = entry.alpha) }.then(modifier)) {
            DashPanel(HomeBars.Dock(Side.BOTTOM, HomeBars.Tint(0, 0)), 0.dp, entry, closable = true)
        }
    }
}

/** A section and the menu bar, below the status bar's [top]. [closable]: it's over something. */
@Composable
internal fun DashPanel(dock: HomeBars.Dock, top: Dp, entry: Entry, closable: Boolean) {
    val orientations = HomeDash.pad?.navigationOrientations?.takeIf { LocalDash.current.keyed } ?: NavigationOrientations.NONE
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
    val presence = animateFloatAsState(if (onMenu) 0f else 1f, dashMotion.fastEffectsSpec(), label = "presence")
    val chosen = MaterialTheme.colorScheme.run {
        highlight(onMenu, Palette.tab, Palette.onAccent, tertiary, onTertiary)
    }
    val pill = rememberPill(shared, chosen.fill, onBar = !onMenu)
    val onOutside = { if (closable) dash.close() }
    val touches = if (dash.keyed) Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, PointerEventPass.Initial)
            HomeDash.byTouch = true
            dash.lastUse = SystemClock.uptimeMillis()
        }
    } else Modifier
    // The scheme page's drawing needs the room.
    val idle = idle(dash.lastUse) && (place as? Place.Within)?.item != QuickSetting.SCHEME.name
    val opening by remember { derivedStateOf { entry.progress > 0f } }
    val hints = remember { Turns() }
    LaunchedEffect(opening, idle) {
        val last = HomeDash.pad?.basics.orEmpty().lastIndex
        // The first in is the last out.
        if (opening) hints.openTo(idle) { if (idle) it else (last - it).coerceAtLeast(0) } else hints.reset()
    }
    val hinted by remember { derivedStateOf { dash.keyed && hints.alpha(0) > 0f } }
    BoxWithConstraints(Modifier.fillMaxSize().then(touches).clickable(remember { MutableInteractionSource() }, null, onClick = onOutside)) {
        val landscape = maxWidth > maxHeight
        val side = orientations.side(navbarDock.side, landscape)
        val dock = HomeBars.Dock(side, navbarDock.tint, navbarDock.navbar)
        val close = CLOSE + CLOSE_INSET * 2 + if (side.vertical) CLOSE_GAP else 0.dp
        val menuStart = BAR_END + if (closable) close else 0.dp
        // With room for the close button even without it, for the same look over home and apps.
        val railHeight = maxHeight - top - close - BAR_END * 2
        val window = WindowSizeClass.BREAKPOINTS_V1.computeWindowSizeClass(maxWidth.value, maxHeight.value)
        val look = TabLook.of(side, orientations, landscape, window, railHeight)
        val thickness = when {
            look == TabLook.CHOSEN -> RAIL_WIDTH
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
        fun Modifier.hinting(here: Boolean, presence: () -> Float) = graphicsLayer { alpha = entry.alpha * presence() }
            .then(if (idle && here) Modifier else Modifier.clearAndSetSemantics {})
        // Overlaid, so the items keep still.
        Box(
            clear.fillMaxSize(),
            contentAlignment = if (side == Side.TOP) Alignment.TopCenter else Alignment.BottomCenter,
        ) {
            var covered by remember { mutableIntStateOf(0) }
            BoxWithConstraints(
                Modifier.fillMaxSize().graphicsLayer { alpha = presence.value }
                    .fadesUnder({ covered * hints.alpha(0) }, atTop = side == Side.TOP)
                    .then(if (onMenu) Modifier.clearAndSetSemantics {} else Modifier)
                    // Within the layers, which clip a row springing past its size.
                    .padding(horizontal = MARGIN),
            ) {
                val row = (maxHeight / ROWS / PITCH).coerceIn(ROW_MIN, ROW_MAX)
                Sections(place, side, row, ratio, entry)
            }
            if (hinted) FlowRow(
                Modifier.onSizeChanged { covered = it.height }.hinting(!onMenu) { presence.value }.padding(horizontal = MARGIN, vertical = 12.dp),
                Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
            ) { Basics(if (side == Side.TOP) Side.TOP else Side.BOTTOM, hints) }
        }
        val beside = (maxWidth - MENU_WIDTH) / 2 - MARGIN * 2
        if (hinted && beside >= BASICS_WIDTH) Box(
            Modifier.align(AbsoluteAlignment.CenterRight).padding(top = top).padding(horizontal = MARGIN).width(beside), Alignment.Center,
        ) {
            Column(Modifier.hinting(onMenu) { 1 - presence.value }, Arrangement.spacedBy(16.dp)) { Basics(Side.RIGHT, hints) }
        }
        AnimatedContent(
            onMenu, Modifier.fillMaxSize().padding(top = top),
            transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
            label = "menus",
        ) { inMiddle ->
            val menus = SharedMenus(shared, this, inMiddle == onMenu, look != TabLook.CHOSEN, pill, chosen.content)
            if (inMiddle) {
                MiddleMenu(place.section, dock, entry, menus, onOutside)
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

/** Nothing has been pressed since the dash opened, or for a while. */
@Composable
private fun idle(lastUse: Long?): Boolean {
    var idle by remember(lastUse) { mutableStateOf(lastUse == null) }
    LaunchedEffect(lastUse) {
        if (lastUse == null) return@LaunchedEffect
        delay(lastUse + BASICS_AFTER_MS - SystemClock.uptimeMillis())
        idle = true
    }
    return idle
}

/** How to use the dash, arriving from [side]. */
@Composable
private fun Basics(side: Side, turns: Turns) {
    val pad = HomeDash.pad ?: return
    for ((turn, hint) in pad.basics.withIndex()) Row(
        Modifier.graphicsLayer { arrive(side, BASIC_TRAVEL, turns.place(turn), turns.alpha(turn)) }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        if (hint.places.isNotEmpty()) PlacesGlyph(pad.current.labels.keys, hint.places, Palette.text, Modifier.size(BASIC_ICON))
        val title = stringResource(hint.basic.title)
        Text(hint.how?.let { stringResource(R.string.basic_how, it.text(), title) } ?: title, style = flatText(BASIC_TEXT))
    }
}

/** Gone by the last [covered] pixels, or the first [atTop]. */
private fun Modifier.fadesUnder(covered: () -> Float, atTop: Boolean) =
    graphicsLayer { compositingStrategy = if (covered() > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent {
        drawContent()
        val gone = covered()
        if (gone <= 0f) return@drawWithContent
        val seen = gone + FADE.toPx()
        val (from, to) = if (atTop) gone to seen else size.height - gone to size.height - seen
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = from, endY = to), blendMode = BlendMode.DstIn)
    }

/** Where the menu bar at [bar] grows from: the navbar or its grip, else past its edge. */
private fun HomeBars.Dock.origin(bar: Rect): Rect = navbar?.at?.toComposeRect()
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
    val fill = lerp(Palette.background.copy(alpha = 0.94f), Color(dock.tint.of(LocalDark.current)), 0.25f)
    return onPlaced { place = Rect(it.positionInRoot(), it.size.toSize()) }.drawBehind {
        val at = lerp(dock.origin(place).translate(-place.topLeft), Rect(Offset.Zero, size), entry.progress)
        val rounded = lerp(dock.navbar?.corner ?: 0f, corner().toPx(), entry.progress).coerceAtLeast(0f)
        drawRoundRect(fill, at.topLeft, at.size, CornerRadius(rounded), alpha = entry.alpha)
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
            section, dock.side.vertical, look, menus, Modifier.padding(clear),
        ) { entry.enters { it.ordinal } }
    }
}

/** The navbar's dash button. For touch; the device's buttons close it by going out. */
@Composable
private fun Close(entry: Entry) {
    val dash = LocalDash.current
    val title = stringResource(R.string.close)
    Box(
        Modifier.padding(CLOSE_INSET).size(CLOSE).graphicsLayer { alpha = entry.alpha }.tappable(CircleShape) { dash.close() },
        Alignment.Center,
    ) {
        DashIcon(
            Modifier.size(CLOSE_LOGO)
                .onGloballyPositioned { at -> entry.dash[HomeBars.DASH] = { if (at.isAttached) Rect(at.positionInRoot(), at.size.toSize()) else null } }
                .graphicsLayer { alpha = if (entry.flies(HomeBars.DASH)) 0f else 1f }.semantics { contentDescription = title },
        )
    }
}

/** The menus, one pill sliding between them; each [enters]. */
@Composable
private fun Tabs(
    section: Section, vertical: Boolean, look: TabLook, menus: SharedMenus, modifier: Modifier, enters: (Section) -> Modifier,
) {
    val all = Section.entries
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = if (vertical) maxWidth else maxWidth / all.size
        val label = labelSize(all, look.size, if (look.beside) width - TAB_FRAME - look.gap - 8.dp else width - 4.dp)
        // The pill comes from another tab under that one's icon.
        fun Modifier.under(menu: Section) = zIndex(if (menu == section) -1f else 0f).then(enters(menu))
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
    val tint by animateColorAsState(if (on) onPill else Palette.textSecondary, dashMotion.fastEffectsSpec(), label = "tint")
    val chosenOnly = look == TabLook.CHOSEN
    val named = on || !chosenOnly
    val icon = @Composable { frame: Modifier ->
        Box(frame, contentAlignment = Alignment.Center) {
            Pill(on, Modifier.matchParentSize())
            MenuIcon(
                menu, tint, if (on) tint else Palette.accent,
                Modifier.icon(menu).then(if (chosenOnly) Modifier.fillMaxSize(RAIL_ICON) else Modifier.size(TAB_ICON))
                    .then(if (named) Modifier else Modifier.semantics { contentDescription = title }),
            )
        }
    }
    val label = @Composable {
        val ink by animateColorAsState(if (on) Palette.accent else Palette.textSecondary, dashMotion.fastEffectsSpec(), label = "label")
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
                val frame = Modifier.weight(1f, fill = false)
                icon(if (chosenOnly) frame.heightIn(max = TAB_FRAME).aspectRatio(1f, matchHeightConstraintsFirst = true) else frame.size(TAB_FRAME))
                AnimatedVisibility(
                    named,
                    enter = expandVertically(dashMotion.fastSpatialSpec()) + fadeIn(dashMotion.fastEffectsSpec()),
                    exit = shrinkVertically(dashMotion.fastSpatialSpec()) + fadeOut(dashMotion.fastEffectsSpec()),
                ) { label() }
            }
        }
    }
}

/** In from [side], [distance] off with [at] 0 and there at 1. */
private fun GraphicsLayerScope.arrive(side: Side, distance: Dp, at: Float, shown: Float) {
    val off = (1 - at) * distance.toPx()
    val scale = lerp(BASIC_FROM, 1f, at)
    alpha = shown
    scaleX = scale
    scaleY = scale
    when (side) {
        Side.LEFT -> translationX = -off
        Side.TOP -> translationY = -off
        Side.RIGHT -> translationX = off
        Side.BOTTOM -> translationY = off
    }
}

/** On [icon]'s path, from the root's corner, to where it has the alpha [landed]; unseen but while it flies. */
private fun Modifier.flying(entry: Entry, icon: String, landed: () -> Float) = graphicsLayer {
    // Read first to run each frame: the places aren't observed.
    val progress = entry.progress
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
                return@AnimatedContent (scaleIn(dashMotion.fastSpatialSpec(), from) + fadeIn(dashMotion.fastEffectsSpec())) togetherWith
                    (scaleOut(dashMotion.fastSpatialSpec(), to) + fadeOut(dashMotion.fastEffectsSpec()))
            }
            // Wrapping round carries on the same way.
            val step = targetState.section.ordinal - initialState.section.ordinal
            val on = if (abs(step) == Section.entries.lastIndex) step < 0 else step > 0
            val way = if (on) 1 else -1
            fun away(by: Int, width: Int, height: Int) = if (side.vertical) IntOffset(0, by * height / 3) else IntOffset(by * width / 3, 0)
            (slideIn(dashMotion.fastSpatialSpec()) { away(way, it.width, it.height) } + fadeIn(dashMotion.fastEffectsSpec())) togetherWith
                (slideOut(dashMotion.fastSpatialSpec()) { away(-way, it.width, it.height) } + fadeOut(dashMotion.fastEffectsSpec()))
        },
        label = "section",
    ) { shown ->
        val section = shown.section
        val apps = HomeDash.allApps
        val at = if (place.shown() == shown) place else shown.start
        val page by remember(shown) { derivedStateOf { dash.shown(at) } }
        val (setting, items) = page
        val whole = Modifier.fillMaxSize().graphicsLayer { alpha = entry.alpha }
        val modes = items.mapNotNull { it.look as? ItemLook.Mode }
        val splits = section == Section.SHORTCUTS || modes.isNotEmpty()
        Box(Modifier.fillMaxSize(), if (side.vertical) Alignment.TopStart else Alignment.TopCenter) {
            Box(Modifier.widthIn(max = if (splits) SPLIT_MAX else LIST_MAX).fillMaxSize()) {
                when {
                    section == Section.MEDIA -> Player(items, whole)
                    section == Section.ALL_APPS && apps !is Loadable.Loaded -> Loaded(
                        apps, whole, color = Palette.accent,
                        failed = { Notice(UiR.drawable.ic_sl_warning, stringResource(R.string.apps_failed), it.message, whole) },
                    ) {}
                    items.isEmpty() ->
                        if (section == Section.NOTIFICATIONS) Notice(section.icon, stringResource(R.string.no_notifications), null, whole)
                        else Notice(section.icon, stringResource(R.string.no_apps), stringResource(R.string.no_apps_note), whole)
                    else -> {
                        val chosen = if (dash.keyed) {
                            val on = dash.keys().highlighted(at)
                            items.indexOfFirst { it.key.name == on }.coerceAtLeast(0)
                        } else {
                            null
                        }
                        val on = chosen?.let(items::getOrNull)
                        val list = @Composable { modifier: Modifier ->
                            SectionItems(section, chosen, at !is Place.OnMenu, items, row, entry, modifier, underTitle = setting != null)
                        }
                        val beside = Modifier.padding(vertical = LIST_END).then(entry.enters { 0 })
                        if (setting != null) Column(Modifier.fillMaxSize()) {
                            PageTitle(setting, row, Modifier.padding(top = LIST_END).graphicsLayer { alpha = entry.alpha }) { dash.press(DashKey.OUT) }
                            if (modes.isEmpty()) list(Modifier.weight(1f))
                            else ModesPage(((on?.look as? ItemLook.Mode) ?: modes.first { it.current }).mode, list, beside, Modifier.weight(1f))
                        } else when {
                            on != null && section == Section.SHORTCUTS ->
                                Row(Modifier.fillMaxSize(), Arrangement.spacedBy(MARGIN), Alignment.CenterVertically) {
                                    list(Modifier.weight(1f))
                                    AppPreview(on, ratio, beside.weight(PREVIEW).fillMaxHeight()) { dash.touch(section, on) }
                                }
                            else -> list(Modifier)
                        }
                    }
                }
            }
        }
    }
}

/** The modes' [list], and a [drawing] of the one [shown], under it in portrait. */
@Composable
private fun ModesPage(
    shown: DashMode, list: @Composable (Modifier) -> Unit, drawing: Modifier, modifier: Modifier,
) = BoxWithConstraints(modifier.fillMaxWidth()) {
    if (maxWidth > maxHeight) Row(Modifier.fillMaxSize(), Arrangement.spacedBy(MARGIN)) {
        list(Modifier.weight(1f))
        ModeDrawing(shown, drawing.weight(MODE_SHARE).fillMaxHeight())
    } else Column(Modifier.fillMaxSize()) {
        list(Modifier.weight(1f, fill = false))
        ModeDrawing(shown, drawing.weight(1f).fillMaxWidth())
    }
}

/** [chosen], if any, is kept in view, and highlighted while [focused]. */
@Composable
private fun SectionItems(
    section: Section, chosen: Int?, focused: Boolean, items: List<DashItem>, row: Dp, entry: Entry, modifier: Modifier, underTitle: Boolean,
) {
    val dash = LocalDash.current
    BoxWithConstraints(if (underTitle) modifier else modifier.fillMaxHeight()) {
        val centre = with(LocalDensity.current) { ((maxHeight - row) / 2).roundToPx() }
        val list = if (chosen == null) rememberLazyListState() else rememberLazyListState(chosen, -centre)
        if (chosen != null) LaunchedEffect(chosen, items.getOrNull(chosen)?.look) { list.centre(chosen) }
        LazyColumn(
            if (underTitle) Modifier.fillMaxWidth() else Modifier.fillMaxSize(), list,
            contentPadding = PaddingValues(vertical = LIST_END),
            verticalArrangement = if (underTitle) Arrangement.Top else Arrangement.Center,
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
                val enters = remember(entry, index) { entry.enters { index - list.firstVisibleItemIndex } }
                val moves = dashMotion.run { Modifier.animateItem(fastEffectsSpec(), fastSpatialSpec(), fastEffectsSpec()) }
                Column(moves.padding(top = above).then(placed).then(enters)) {
                    item.heading?.let { HeadingText(it, row, Modifier) }
                    ItemView(item, focused && index == chosen, row, { flies && entry.flies(name) }) {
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
        val shown = layoutInfo.visibleItemsInfo
        if (shown.isEmpty()) return scrollToItem(index)
        // From no more than a screen away, by the size of the rows in view.
        val near = if (index > shown.last().index) maxOf(index - shown.size * 2, firstVisibleItemIndex) else minOf(index + shown.size, firstVisibleItemIndex)
        if (near != firstVisibleItemIndex) scrollToItem(near)
        val seen = layoutInfo.visibleItemsInfo
        val row = seen.run { last().offset + last().size - first().offset } / seen.size.toFloat()
        animateScrollBy((index - seen[seen.size / 2].index) * row, dashMotion.fastSpatialSpec())
        if (off() == null) scrollToItem(index)
    }
    off()?.let { animateScrollBy(it, dashMotion.fastSpatialSpec()) }
}

/** Tells [onPlaced] where its [icon] is from the root, null once it's gone. */
private fun Modifier.iconPlaced(icon: Rect, onPlaced: (() -> Rect?) -> Unit) = onGloballyPositioned { at ->
    onPlaced { if (at.isAttached) icon.translate(at.positionInRoot()) else null }
}

/** In place of a section's items: it has none, or why it can't show them. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Notice(icon: Int, title: String, reason: String?, modifier: Modifier) {
    Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.size(96.dp).background(Palette.tonal, MaterialShapes.Cookie9Sided.toShape()), Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(48.dp), tint = Palette.onTonal)
        }
        Spacer(Modifier.height(16.dp))
        Text(title, style = flatText(24.sp, FontWeight.SemiBold, Palette.text), textAlign = TextAlign.Center)
        if (reason != null) Text(reason, style = flatText(18.sp, color = Palette.textSecondary), textAlign = TextAlign.Center)
    }
}

internal val PILL_HEIGHT = 132.dp

/** Shows [HomeDash.named] over the phone remote too. */
@Composable
fun PhoneModePill(modifier: Modifier = Modifier) {
    val named = HomeDash.named
    LaunchedEffect(named) { named?.let { HomeDash.expire(it) } }
    Box(modifier.fillMaxWidth().height(PILL_HEIGHT)) { ModePill(named) }
}

/** The mode just changed to, for a moment. */
@Composable
internal fun ModePill(named: NamedMode?) {
    val opener = HomeDash.pad?.takeIf { it.isNew }?.opener
    AnimatedContent(
        named,
        Modifier.fillMaxSize(),
        transitionSpec = {
            (scaleIn(dashMotion.fastSpatialSpec(), 0.7f) + fadeIn(dashMotion.fastEffectsSpec())) togetherWith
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
                Icon(painterResource(shown.mode.icon), null, Modifier.padding(4.dp).size(56.dp), tint = Palette.onAccent)
                Column {
                    val name = shown.mode.name.text()
                    Text(
                        shown.app?.let { stringResource(R.string.app_mode, it, name) } ?: name,
                        style = flatText(30.sp, FontWeight.SemiBold, Palette.onAccent), maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                    )
                    opener?.let { Text(stringResource(R.string.mode_opener, it.title.text()), style = flatText(19.sp, color = Palette.onAccent), maxLines = 1) }
                }
            }
        }
    }
}
