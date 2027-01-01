package io.github.cfraz89.slipstream

import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.indication
import androidx.compose.material3.ripple
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as Bounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import io.github.cfraz89.slipstream.launcher.HomeActivity
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.DashIcon
import io.github.cfraz89.slipstream.launcher.DashPad
import io.github.cfraz89.slipstream.launcher.LocalDark
import io.github.cfraz89.slipstream.launcher.PhoneDash
import io.github.cfraz89.slipstream.launcher.R as LauncherR
import io.github.cfraz89.slipstream.launcher.ShortcutStore
import io.github.cfraz89.slipstream.launcher.Weather
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.concurrent.thread

/** The navbar and status bar, drawn by the launcher over the apps, which take insets for them. */
object BarWindow {
    // Of the navbar's content height.
    /** Along the bar, per button. */
    private const val BUTTON = 1.3f
    private const val GLYPH = 0.65f
    /** The dash's button, as large as the taskbar's icons. */
    private const val MARK = 0.92f
    /** A held app icon's size. */
    private const val PRESSED_SCALE = 0.85f
    /** Before the taskbar's pill, of the navbar's thickness. */
    private const val TASKBAR_GAP = 0.1f
    private const val STACKED_GAP = 0.25f
    /** After the status: less on a vertical bar, where it ends in a short line. */
    private const val STATUS_END = 0.5f
    private const val STACKED_STATUS_END = 0.2f
    /** Of the status bar's content height. */
    private const val SLIM_STATUS = 1.8f
    private const val MODE_SIZE = 0.72f
    /** The bar shows this long from a touch on its grip. */
    private const val REVEAL_MS = 5_000L
    /** The grip's pill, of the bar's thickness. */
    private const val GRIP_LENGTH = 1.5f
    private const val GRIP_THICKNESS = 0.12f
    private const val GRIP_ALPHA = 0.7f
    /** How far inward of the grip a swipe may start, and how far it must travel. */
    private const val SWIPE_START_DP = 32
    private const val SWIPE_DP = 40
    /** Over home, blurred behind. */
    private const val TINT = 0.6f
    val tint = HomeBars.Tint(dark = tint(BarColors.DARK), light = tint(BarColors.LIGHT))
    private fun tint(colors: BarColors) = colors.background.copy(alpha = TINT).toArgb()
    private val main = Handler(Looper.getMainLooper())

    /** Blocks. */
    fun show(context: Context, layout: Navbar.Layout): Runnable? {
        val view = layout.display
        val id = Shell.displayId ?: return null
        val apps = Rect(layout.apps).apply { offset(-view.left, -view.top) }
        val whole = Rect(0, 0, view.width(), view.height())
        val collapses = layout.bars.isNotEmpty()
        val grip = layout.bar?.takeIf { collapses }
            ?.let { Navbar.grip(context, it, view).apply { offset(-view.left, -view.top) } }
        val shown = Shown(context, Place.Device(view, grips = collapses))
        val insets = Rect(apps.left, apps.top, view.width() - apps.right, view.height() - apps.bottom)
        val panels = layout.bars.associate {
            val rect = Rect(it.rect).apply { offset(-view.left, -view.top) }
            val status = it.kind == Navbar.Kind.STATUS
            val look = shown.look(it.kind)
            val flat = Navbar.strip(context, it).apply {
                offset(-view.left, -view.top)
                // Behind the status bar's corner, which apps leave blank too.
                if (it.vertical) top = 0
            }
            it.kind to HomeBars.Panel(
                rect, if (status) 0f else Navbar.corner(it.thickness), tint, flat, solid = it.vertical, Derived { look.value.flat },
                // The status bar leaves no grip: it slides off the screen, and back with the navbar.
                grip = if (status && collapses) Rect(rect).apply { offset(0, -rect.height()) } else grip,
                collapsed = Derived { look.value.collapsed },
                hidden = Derived { look.value.hidden },
            ) { collapsed -> shown.Panel(it, collapsed) }
        }
        val dock = HomeBars.Dock(Navbar.side(context, layout), tint, panels[Navbar.Kind.NAVBAR])
        val bars = HomeBars.Bars(id, insets, panels.values.toList(), dock, view, dashTop = layout.status?.thickness ?: 0)
        main.post { HomeBars.current = bars }
        val immersive = if (collapses) Navbar.beside(whole, grip) else null
        Shell.setApps(apps, ComponentName(context, HomeActivity::class.java), immersive)
        val swipe = if (!collapses) null else {
            val px = ScreenStream.density(context, DevicePrefs.current(context), null) / 160f
            val top = layout.status?.let { Rect(0, 0, whole.right, it.thickness) }
            EdgeSwipe(listOfNotNull(grip, top).map { GripSwipe(it, whole, px) }, shown)
        }
        edge = swipe
        return Runnable {
            if (edge === swipe) edge = null
            main.post {
                if (HomeBars.current === bars) HomeBars.current = null
                shown.close()
            }
        }
    }

    /** Any of [gestures] reveals [shown]. */
    private class EdgeSwipe(val gestures: List<GripSwipe>, val shown: Shown)

    /** A swipe that may reveal the bars, from where it began. */
    private class Swipe(val x: Float, val y: Float, val gestures: List<GripSwipe>)

    @Volatile private var edge: EdgeSwipe? = null
    /** On the touch thread. */
    private var swiping: Swipe? = null

    /** From a collapsed bar's [grip], with room inward for a gloved finger, in display pixels. */
    internal class GripSwipe(grip: Rect, view: Rect, px: Float) {
        private val distance = (SWIPE_DP * px).toInt()
        private val reach = (SWIPE_START_DP * px).toInt()
        private val vertical = grip.height() == view.height()
        private val inward = if (vertical) grip.left == view.left else grip.top == view.top
        private val zone = Rect(grip).apply {
            if (vertical) {
                if (inward) right += reach else left -= reach
            } else {
                if (inward) bottom += reach else top -= reach
            }
        }

        fun starts(x: Float, y: Float) = zone.contains(x.toInt(), y.toInt())
        fun reveals(dx: Float, dy: Float): Boolean {
            val travel = if (vertical) dx else dy
            return if (inward) travel >= distance else travel <= -distance
        }
    }

    /** A swipe in from a collapsed bar's edge reveals them all. */
    fun touched(action: Int, pointer: Int, x: Float, y: Float) {
        val edge = edge ?: return
        if (pointer != 0) return
        when (action) {
            Touch.DOWN -> swiping = Swipe(x, y, edge.gestures.filter { it.starts(x, y) }).takeIf { edge.shown.swipeable }
            Touch.MOVE -> swiping?.let { from ->
                if (from.gestures.any { it.reveals(x - from.x, y - from.y) }) {
                    swiping = null
                    main.post { edge.shown.reveal() }
                }
            }
            else -> swiping = null
        }
    }

    private class State(read: () -> BarModules, settings: Context) {
        val modules by PrefState(Profiles.prefs(settings), read)
        val parts get() = modules.shown()
        var status by mutableStateOf<Navbar.Status?>(null)
        /** As [Taskbar.arrange] gives them. */
        var apps by mutableStateOf(emptyList<String>())
        /** Apps the taskbar has room for, as laid out. */
        var capacity by mutableIntStateOf(0)
    }

    internal class GripReveal(private val scope: CoroutineScope) {
        var visible by mutableStateOf(false)
            private set
        private var recollapse: kotlinx.coroutines.Job? = null

        fun reveal() {
            visible = true
            recollapse?.cancel()
            recollapse = scope.launch {
                delay(REVEAL_MS)
                visible = false
            }
        }
    }

    /** Where bars are drawn. Those not [live] are inert, the taskbar showing the favourites. */
    sealed class Place(val live: Boolean) {
        /** Placed relative to [view]. With [grips], they collapse under an immersive app. */
        data class Device(val view: Rect, val grips: Boolean = false) : Place(live = true)
        /** The navbar alone, on the phone remote. */
        data class Phone(val connected: Boolean) : Place(connected)
        data object Settings : Place(live = false)
    }

    /** Worked out on each read, so it's right on any thread. */
    private class Derived<T>(private val of: () -> T) : androidx.compose.runtime.State<T> {
        override val value get() = of()
    }

    /** The bars' contents. [settings] is read for the profile's choices. */
    class Shown(private val settings: Context, private val place: Place) {
        private val device = place as? Place.Device
        private val preview = !place.live
        /** The phone remote is dark in any theme. */
        private val colors @Composable get() = if (place is Place.Phone) BarColors.DARK else BarColors.themed
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        private val state = State(::modules, settings)
        private val grip = GripReveal(scope)
        private val looks = Navbar.Kind.entries.associateWith { kind ->
            Derived {
                val seen = Dash.seen
                NavbarLook.of(kind, !preview && HomeDash.covered, seen.immersive, device?.grips == true, grip.visible, Dash.isOpen)
            }
        }

        private fun modules() = Navbar.modules(settings).let { if (place is Place.Phone) it.navbarAlone() else it }

        fun look(kind: Navbar.Kind): androidx.compose.runtime.State<NavbarLook> = looks.getValue(kind)

        /** Whether a swipe has collapsed bars to reveal. */
        val swipeable get() = looks.values.all { it.value.collapsed }

        init {
            scope.launch { Navbar.statuses(settings).collect { state.status = it } }
            scope.launch { refreshTemperature() }
            if (!preview) scope.launch {
                snapshotFlow { Triple(Dash.favourites, Dash.seen.recent, state.capacity) }.collect { (favourites, recent, capacity) ->
                    state.apps = Taskbar.arrange(state.apps, favourites, recent, capacity)
                }
            }
        }

        /** [bar], placed on black in [view]. */
        @Composable
        fun Content(bar: Navbar.Bar, view: Rect) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.at(bar, view).background(colors.background)) { Panel(bar, collapsed = false) }
            }
        }

        /** [bar] alone, filling its window, or its grip. */
        @Composable
        fun Panel(bar: Navbar.Bar, collapsed: Boolean) {
            val ripple = RippleConfiguration(colors.foreground,RippleAlpha(0.3f, 0.2f, 0.15f, 0.3f))
            CompositionLocalProvider(LocalRippleConfiguration provides ripple) {
                if (collapsed && bar.kind == Navbar.Kind.NAVBAR) {
                    Grip(bar)
                } else {
                    val size = Modifier.requiredSize(bar.rect.width().toFloat().dp(), bar.rect.height().toFloat().dp())
                    Box(size) { Modules(bar) }
                    if (bar.kind == Navbar.Kind.STATUS) ScreenCorners(size)
                }
            }
        }

        /** Black outside the screen's rounded top corners. */
        @Composable
        fun ScreenCorners(modifier: Modifier) {
            val radius = Navbar.screenCorner(settings).dp()
            Canvas(modifier.clipToBounds()) {
                val r = radius.toPx()
                val corners = Path().apply {
                    addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, r))
                    // Past the bar's end, so only its top is rounded.
                    addRoundRect(RoundRect(0f, 0f, size.width, size.height + 2 * r, CornerRadius(r)))
                    fillType = PathFillType.EvenOdd
                }
                clipRect(0f, 0f, size.width, minOf(r, size.height)) { drawPath(corners, Color.Black) }
            }
        }

        /** A pill across the strip, which shows the bars for [REVEAL_MS] when touched anywhere. */
        @Composable
        private fun Grip(bar: Navbar.Bar) {
            Box(Modifier.fillMaxSize().clickable { reveal() }, contentAlignment = Alignment.Center) {
                val long = (bar.thickness * GRIP_LENGTH).dp()
                val thin = (bar.thickness * GRIP_THICKNESS).dp()
                Box(
                    (if (bar.vertical) Modifier.size(thin, long) else Modifier.size(long, thin))
                        .background(colors.foreground.copy(alpha = GRIP_ALPHA), CircleShape),
                )
            }
        }

        fun reveal() = grip.reveal()

        @Composable
        private fun Modifier.at(bar: Navbar.Bar, view: Rect): Modifier {
            val r = bar.rect
            return offset((r.left - view.left).toFloat().dp(), (r.top - view.top).toFloat().dp())
                .size(r.width().toFloat().dp(), r.height().toFloat().dp())
                .clip(if (bar.kind == Navbar.Kind.STATUS) RectangleShape else RoundedCornerShape(Navbar.corner(bar.thickness).dp()))
        }

        fun close() = scope.cancel()

        private suspend fun refreshTemperature() =
            snapshotFlow { Navbar.Part.TEMPERATURE in state.parts }.collectLatest { shown ->
                while (shown) {
                    // May wait on the network.
                    withContext(Dispatchers.IO) { Navbar.refreshTemperature(settings) }
                    delay(Weather.refreshIn())
                }
            }

        private fun tap(on: View, action: () -> Unit) {
            if (preview) return
            // The remote's other buttons do.
            if (place is Place.Phone) on.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            thread(name = "slipstream-bar") { action() }
            // Use of a revealed bar keeps it up.
            if (grip.visible) reveal()
        }

        /** [bar]'s in order, the flexible ones sharing the room the rest leave. */
        @Composable
        fun Modules(bar: Navbar.Bar, modules: List<Navbar.Part> = state.modules.shown(bar.kind)) {
            val end = endInset(bar)
            val none = 0f.dp()
            val inset = { part: Navbar.Part? -> if (part != null && part.status) end else none }
            val items: @Composable (Modifier) -> Unit = { flex ->
                modules.forEachIndexed { i, part ->
                    Gap(bar, modules.getOrNull(i - 1), part)
                    Module(bar, part, if (part.flexible) flex else Modifier)
                }
            }
            if (bar.vertical) {
                Column(
                    Modifier.fillMaxSize().padding(top = inset(modules.firstOrNull()), bottom = inset(modules.lastOrNull())),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { items(Modifier.weight(1f).fillMaxWidth()) }
            } else {
                Row(
                    Modifier.fillMaxSize().padding(start = inset(modules.firstOrNull()), end = inset(modules.lastOrNull())),
                    verticalAlignment = Alignment.CenterVertically,
                ) { items(Modifier.weight(1f).fillMaxHeight()) }
            }
        }

        /** Between [previous] and [part] when both are status modules. */
        @Composable
        private fun Gap(bar: Navbar.Bar, previous: Navbar.Part?, part: Navbar.Part) {
            if (previous?.status != true || !part.status) return
            val h = statusHeight(bar)
            Spacer(Modifier.size((h * if (bar.vertical) STACKED_GAP else 0.4f).dp()))
        }

        /** Between a status module and the bar's end. */
        @Composable
        private fun endInset(bar: Navbar.Bar): Dp =
            (statusHeight(bar) * if (bar.vertical) STACKED_STATUS_END else STATUS_END).dp()

        /** The content height status modules are drawn for: past the slim bar's, whose text would be tiny. */
        private fun statusHeight(bar: Navbar.Bar) =
            Navbar.contentHeight(bar.thickness, bar.padding) * if (bar.kind == Navbar.Kind.STATUS) SLIM_STATUS else 1f

        val temperature get() = state.status?.temperature

        private val previewPad: DashPad? by lazy { Mappings.active(settings).within(null).let { Dash.pad(settings, it, it.default) } }

        /** The device's, with an app in front and a choice of modes for it. */
        val pad: DashPad? get() = (if (preview) previewPad else HomeDash.pad.takeIf { HomeDash.front != null })?.takeIf { it.modes.size > 1 }

        /** One module as the bar draws it; a flexible one fills [modifier]. */
        @Composable
        fun Module(bar: Navbar.Bar, part: Navbar.Part, modifier: Modifier = Modifier) {
            val h = if (part.status) statusHeight(bar) else Navbar.contentHeight(bar.thickness, bar.padding).toFloat()
            val stacked = bar.vertical
            val iconHeight = (h * LocalBarScale.current).roundToInt()
            val status = state.status
            val colors = colors
            val ink = colors.foreground
            val text = TextStyle(color = ink,fontSize = (h * if (stacked) 0.3f else 0.36f).sp())
            when (part) {
                Navbar.Part.BUTTONS -> {
                    val buttons: @Composable () -> Unit = {
                        Button(bar, h, { Dash.back(settings) }) { Glyph(h, R.drawable.ic_sl_nav_back, stringResource(R.string.back)) }
                        Button(bar, h, { if (place is Place.Phone) PhoneDash.open() else Dash.toggle(settings) }) {
                            val dash = stringResource(R.string.dash)
                            CompositionLocalProvider(LocalDark provides (colors == BarColors.DARK)) {
                                DashIcon(
                                    Modifier.size((h * MARK).dp()).placed(bar, HomeBars.DASH)
                                        .semantics { contentDescription = dash },
                                )
                            }
                        }
                    }
                    if (stacked) Column(modifier) { buttons() } else Row(modifier.fillMaxHeight()) { buttons() }
                }
                Navbar.Part.MODE -> pad?.let { pad ->
                    val name = stringResource(R.string.switchgear)
                    val title = HomeDash.front?.let { stringResource(LauncherR.string.setting_app, name, it.label) } ?: stringResource(part.title)
                    val description = "$title: ${pad.current.name.text()}"
                    Button(bar, h, { Dash.front?.let { Modes.next(settings, it) } }, modifier) {
                        Icon(painterResource(pad.current.icon), description, Modifier.size((h * MODE_SIZE).dp()), tint = ink)
                    }
                }
                Navbar.Part.TASKBAR -> TaskbarContent(bar, modifier)
                Navbar.Part.SPACER -> Spacer(modifier)
                Navbar.Part.SIGNAL -> Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                    status?.network?.takeIf { status.signal != null }?.let {
                        BasicText(it, style = text.copy(fontSize = (h * 0.28f).sp()))
                        Spacer(Modifier.width((h * 0.12f).dp()))
                    }
                    Canvas(Modifier.width(Navbar.signalWidth(h.toInt()).dp()).height((h * 0.4f).dp())) {
                        drawIntoCanvas {
                            Navbar.drawSignal(it.nativeCanvas, size.width, size.height / 2, iconHeight, status?.signal, ink.toArgb())
                        }
                    }
                }
                Navbar.Part.BATTERY -> {
                    val icon: @Composable () -> Unit = {
                        Canvas(Modifier.width(Navbar.batteryWidth(h.toInt()).dp()).height((h * 0.36f).dp())) {
                            if (status != null) drawIntoCanvas {
                                Navbar.drawBattery(it.nativeCanvas, size.width, size.height / 2, iconHeight, status, colors)
                            }
                        }
                    }
                    val level = "${status?.battery ?: "-"}%"
                    if (stacked) {
                        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                            icon()
                            Spacer(Modifier.height((h * 0.15f).dp()))
                            BasicText(level, style = text)
                        }
                    } else {
                        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                            icon()
                            Spacer(Modifier.width((h * 0.15f).dp()))
                            BasicText(level, style = text)
                        }
                    }
                }
                Navbar.Part.TEMPERATURE -> BasicText(status?.temperature ?: "-", modifier, style = text)
                Navbar.Part.CLOCK -> BasicText(clockTime(), modifier, style = text)
            }
        }

        @Composable
        private fun Glyph(h: Float, icon: Int, label: String) =
            Icon(painterResource(icon), label, Modifier.size((h * GLYPH).dp()), tint = colors.foreground)

        /** Touched across the whole bar; ripples on a circle round its [icon]. */
        @Composable
        private fun Button(
            bar: Navbar.Bar,
            h: Float,
            action: () -> Unit,
            modifier: Modifier = Modifier,
            icon: @Composable () -> Unit,
        ) {
            val source = remember { MutableInteractionSource() }
            val view = LocalView.current
            val length = (h * BUTTON).dp()
            Box(
                (if (bar.vertical) modifier.fillMaxWidth().height(length) else modifier.fillMaxHeight().width(length))
                    // Compose focuses the first one when an app is sent keys.
                    .focusProperties { canFocus = place !is Place.Device }
                    .clickable(source, null) { tap(view, action) },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(h.dp()).clip(CircleShape).indication(source, ripple()), contentAlignment = Alignment.Center) { icon() }
            }
        }

        /** Hours and minutes, without AM/PM, ticking on the minute. */
        @Composable
        private fun clockTime(): String {
            val pattern = if (android.text.format.DateFormat.is24HourFormat(settings)) "H:mm" else "h:mm"
            val time by androidx.compose.runtime.produceState(android.text.format.DateFormat.format(pattern, System.currentTimeMillis()).toString(), pattern) {
                while (true) {
                    val now = System.currentTimeMillis()
                    value = android.text.format.DateFormat.format(pattern, now).toString()
                    kotlinx.coroutines.delay(60_000 - now % 60_000)
                }
            }
            return time
        }

        /** As many apps as fit in [modifier]'s space, or all of them, scrolling, on the phone; on a pill that sets them apart. */
        @Composable
        private fun TaskbarContent(bar: Navbar.Bar, modifier: Modifier) {
            val t = bar.thickness.toFloat()
            val across = t - 2 * bar.padding
            val pitch = t * Taskbar.PITCH
            BoxWithConstraints(modifier, contentAlignment = if (bar.vertical) Alignment.TopCenter else Alignment.CenterStart) {
                val gap = t * TASKBAR_GAP
                val scale = LocalBarScale.current
                val room = with(LocalDensity.current) { (if (bar.vertical) maxHeight else maxWidth).toPx() } / scale - gap
                val scrolls = place is Place.Phone
                val capacity = if (scrolls) Int.MAX_VALUE else maxOf(0, (room / pitch).toInt())
                LaunchedEffect(state, capacity) { state.capacity = capacity }
                val apps = if (preview) {
                    remember(capacity) { Taskbar.arrange(emptyList(), ShortcutStore.all(settings), emptyList(), capacity) }
                } else {
                    state.apps
                }
                if (apps.isEmpty()) return@BoxWithConstraints
                val pill = (if (bar.vertical) Modifier.padding(top = gap.dp()) else Modifier.padding(start = gap.dp()))
                    .clip(RoundedCornerShape(50)).background(colors.pill)
                    .then(
                        when {
                            !scrolls -> Modifier
                            bar.vertical -> Modifier.verticalScroll(rememberScrollState())
                            else -> Modifier.horizontalScroll(rememberScrollState())
                        },
                    )
                val cells: @Composable () -> Unit = {
                    for (entry in apps) {
                        Cell(bar, pitch, across, !preview && Taskbar.appOf(entry) == Dash.front, { DeviceDisplay.switchTo(settings, entry) }) { size ->
                            DrawableImage(
                                Taskbar.icon(settings, entry),
                                Modifier.size(size).placed(bar, entry).semantics { contentDescription = Taskbar.label(settings, entry) },
                            )
                        }
                    }
                }
                if (bar.vertical) Column(pill) { cells() } else Row(pill) { cells() }
            }
        }

        /** One of [HomeBars.icons] on the device, left out while it flies. */
        @Composable
        private fun Modifier.placed(bar: Navbar.Bar, key: String): Modifier {
            val view = device?.view ?: return this
            DisposableEffect(key) { onDispose { HomeBars.icons -= key } }
            return onGloballyPositioned {
                val at = it.positionInRoot() + Offset((bar.rect.left - view.left).toFloat(), (bar.rect.top - view.top).toFloat())
                HomeBars.icons[key] = Bounds(at, it.size.toSize())
            }.graphicsLayer { alpha = if (key in HomeBars.away) 0f else 1f }
        }

        /** [pitch] along the bar, [across] it; [content] is given its icon size. */
        @Composable
        private fun Cell(
            bar: Navbar.Bar,
            pitch: Float,
            across: Float,
            active: Boolean,
            action: () -> Unit,
            content: @Composable (Dp) -> Unit,
        ) {
            val t = bar.thickness.toFloat()
            val icon = across * Taskbar.ICON
            val source = remember { MutableInteractionSource() }
            val view = LocalView.current
            val ring = Modifier.size((minOf(across, icon + t * 0.16f)).dp())
            Box(
                (if (bar.vertical) Modifier.size(across.dp(), pitch.dp()) else Modifier.size(pitch.dp(), across.dp()))
                    .clickable(source, null) { tap(view, action) },
                contentAlignment = Alignment.Center,
            ) {
                if (active) Box(ring.border((t * 0.04f).dp(), colors.accent, CircleShape))
                val pressed by source.collectIsPressedAsState()
                val scale by animateFloatAsState(if (pressed) PRESSED_SCALE else 1f, label = "press")
                Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) { content(icon.dp()) }
                // Above the opaque icon.
                Box(ring.clip(CircleShape).indication(source, ripple()))
            }
        }
    }
}

/** Panel pixels to the bar's drawn size, for one drawn off the device. */
val LocalBarScale = compositionLocalOf { 1f }

@Composable
private fun Float.dp(): Dp = with(LocalDensity.current) { (this@dp * LocalBarScale.current).toDp() }

@Composable
private fun Float.sp(): TextUnit = with(LocalDensity.current) { (this@sp * LocalBarScale.current).toSp() }

