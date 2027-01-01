package io.github.cfraz89.slipstream

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Rect
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as Bounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import io.github.cfraz89.slipstream.Navbar.Kind
import io.github.cfraz89.slipstream.launcher.ShortcutStore
import io.github.cfraz89.slipstream.launcher.Wallpapers
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/** Relative to the editor centre, with each edge one unit away. */
private fun nearestEdge(point: Offset): Navbar.Edge = when {
    abs(point.x) > abs(point.y) -> if (point.x > 0) Navbar.Edge.RIGHT else Navbar.Edge.LEFT
    point.y > 0 -> Navbar.Edge.BOTTOM
    else -> Navbar.Edge.TOP
}

private val Navbar.Edge.vertical get() = this == Navbar.Edge.LEFT || this == Navbar.Edge.RIGHT

private val Navbar.Edge.normal: Offset
    get() = when (this) {
        Navbar.Edge.LEFT -> Offset(-1f, 0f)
        Navbar.Edge.RIGHT -> Offset(1f, 0f)
        Navbar.Edge.TOP -> Offset(0f, -1f)
        else -> Offset(0f, 1f)
    }

/** A pill's touch target, along a horizontal bar. */
private val PILL = DpSize(64.dp, 48.dp)
private val PILL_GAP = 8.dp

private val moduleFrame @Composable get() = BarColors.themed.foreground.copy(alpha = 0.16f)

/** A dashed border inside the bounds, rounded to [corner]. */
private fun Modifier.dashedOutline(color: Color, corner: Dp) = drawBehind {
    val stroke = 1.5.dp.toPx()
    val dash = 6.dp.toPx()
    drawRoundRect(
        color,
        topLeft = Offset(stroke / 2, stroke / 2),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius(corner.toPx() - stroke / 2),
        style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash / 1.5f))),
    )
}

/** The navbar's and status bar's modules, sizes and visibility, and the navbar's position. */
class BarsSettings(private val context: Context) {
    /** The [nth] [part] on [kind], or one in the tray. */
    private data class Slot(val part: Navbar.Part, val kind: Kind? = null, val nth: Int = 0)
    private class Drag(val slot: Slot, val pointer: Offset)
    private class Target(val kind: Kind, val index: Int)

    private var modules by mutableStateOf(Navbar.modules(context))
    private var edge by mutableStateOf(Navbar.edge(context))
    private val percents = mutableStateMapOf<Kind, Int>().apply { Kind.entries.forEach { put(it, Navbar.size(context, it)) } }

    private fun percent(kind: Kind) = percents.getValue(kind)

    // Keep the smallest modules touchable while the screen preview shows the exact scale.
    private fun depth(kind: Kind) = ((percent(kind) - Navbar.SIZES.first) / 100f).let {
        if (kind == Kind.STATUS) 40.dp + 12.dp * it else 48.dp + 16.dp * it
    }

    private fun slots(kind: Kind): List<Slot> = modules.shown(kind).let { parts ->
        parts.mapIndexed { i, part -> Slot(part, kind, parts.take(i).count { it == part }) }
    }

    private data class Move(val pointer: Offset, val gripOffset: Offset, val centre: Offset, val auto: Bounds) {
        val edge get() = if (auto.contains(pointer)) Navbar.Edge.AUTO else nearestEdge(
            Offset(pointer.x / centre.x - 1f, pointer.y / centre.y - 1f),
        )
    }

    private var moving by mutableStateOf<Move?>(null)
    private var drag by mutableStateOf<Drag?>(null)
    private val strips = mutableMapOf<Kind, Bounds>()

    private val position get() = moving?.edge ?: edge
    private val target: Target?
        get() {
            val held = drag ?: return null
            val point = held.pointer
            val near = Kind.entries.filter {
                val strip = strips[it]
                it in modules.on && strip != null && strip.inflate(minOf(strip.height, strip.width) / 3).contains(point)
            }
            val kind = near.firstOrNull { strips.getValue(it).contains(point) } ?: near.firstOrNull() ?: return null
            val strip = strips.getValue(kind)
            val along = if (strip.height > strip.width) (point.y - strip.top) / strip.height else (point.x - strip.left) / strip.width
            val count = slots(kind).size + if (held.slot.kind == kind) 0 else 1
            return Target(kind, (along * count).toInt().coerceIn(0, count - 1))
        }

    private fun proposed(kind: Kind): List<Slot> {
        val held = drag?.slot ?: return slots(kind)
        val rest = (slots(kind) - held).toMutableList()
        target?.takeIf { it.kind == kind }?.let { rest.add(it.index, held) }
        return rest
    }

    private fun proposed(): BarModules =
        Kind.entries.filter { it in modules.on }.fold(modules) { all, kind -> all.with(kind, proposed(kind).map { it.part }) }

    private fun save(next: BarModules) {
        modules = next
        Navbar.setModules(context, next)
        Session.current?.barsChanged()
    }

    private fun choose(side: Navbar.Edge) {
        edge = side
        Navbar.setEdge(context, side)
        Session.current?.barsChanged()
    }

    @Composable
    private fun renderer(): BarWindow.Shown {
        val shown = remember { BarWindow.Shown(context, BarWindow.Place.Settings) }
        DisposableEffect(shown) { onDispose { shown.close() } }
        return shown
    }

    @Composable
    fun Preview(panel: Pair<Int, Int>) {
        val (w, h) = panel
        val placed = Navbar.placed(position, w, h)
        val vertical = placed.vertical
        val margin = Navbar.dockMargin(context)
        val held = proposed()
        val statusModules = held.shown(Kind.STATUS)
        val statusHeight = if (statusModules.isEmpty()) 0 else Navbar.thicknessAt(context, Kind.STATUS, percent(Kind.STATUS))
        val length = ((if (vertical) h - statusHeight else w) - 2 * margin).coerceAtLeast(1)
        val thickness = Navbar.thicknessAt(context, Kind.NAVBAR, percent(Kind.NAVBAR))
        val rect = if (vertical) Rect(0, 0, thickness, length) else Rect(0, 0, length, thickness)
        val padding = Navbar.padding(context)
        val bar = Navbar.Bar(rect, vertical, padding)
        val status = Navbar.Bar(Rect(0, 0, w, statusHeight), vertical = false, padding, Kind.STATUS)
        val navbarModules = held.shown(Kind.NAVBAR)
        val shown = renderer()
        val alignment = when (placed) {
            Navbar.Edge.LEFT -> Alignment.CenterStart
            Navbar.Edge.RIGHT -> Alignment.CenterEnd
            Navbar.Edge.TOP -> Alignment.TopCenter
            else -> Alignment.BottomCenter
        }
        BoxWithConstraints(
            Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            val scale = constraints.maxWidth / w.toFloat()
            HomeSketch()
            CompositionLocalProvider(LocalBarScale provides scale) {
                with(LocalDensity.current) {
                    if (statusModules.isNotEmpty()) {
                        Box(
                            Modifier.fillMaxWidth().height((statusHeight * scale).toDp()).background(BarColors.themed.background)
                                .clearAndSetSemantics { contentDescription = context.getString(R.string.status_bar_preview) },
                        ) {
                            shown.Modules(status, statusModules)
                            shown.ScreenCorners(Modifier.fillMaxSize())
                        }
                    }
                    if (navbarModules.isNotEmpty()) {
                        val preview = stringResource(R.string.navbar_preview, stringResource(placed.title))
                        Box(Modifier.fillMaxSize().padding(top = (statusHeight * scale).toDp())) {
                            Box(
                                Modifier.align(alignment).padding((margin * scale).toDp())
                                    .size((rect.width() * scale).toDp(), (rect.height() * scale).toDp())
                                    .clip(RoundedCornerShape((Navbar.corner(thickness) * scale).toDp()))
                                    .background(BarColors.themed.background)
                                    .clearAndSetSemantics { contentDescription = preview },
                            ) { shown.Modules(bar, navbarModules) }
                        }
                    }
                }
            }
        }
    }

    /** Stand-in while the display server renders a still or the bar is being dragged. */
    @Composable
    private fun HomeSketch() {
        var revision by remember { mutableIntStateOf(0) }
        DisposableEffect(context) {
            val prefs = Profiles.prefs(context)
            val changed: () -> Unit = { revision++ }
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> changed() }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        val wallpaper = remember(revision) { Wallpapers.choice(context) }
        WallpaperThumb(context, wallpaper, Modifier.fillMaxSize())
    }

    @Composable
    fun Editor(panel: Pair<Int, Int>) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pageMargin)) {
            Workspace(panel)
        }
    }

    /** For drawing modules at the editor's scale. */
    private fun sampleBar(vertical: Boolean) =
        Navbar.Bar(if (vertical) Rect(0, 0, 48, 600) else Rect(0, 0, 600, 48), vertical, 2)

    @Composable
    private fun Workspace(panel: Pair<Int, Int>) {
        val placed = Navbar.placed(position, panel.first, panel.second)
        val dock = Navbar.placed(edge, panel.first, panel.second)
        val navbar = Kind.NAVBAR in modules.on
        val bar =remember(placed.vertical, navbar) { sampleBar(navbar && placed.vertical) }
        val shown = renderer()
        var origin by remember { mutableStateOf(Offset.Zero) }
        val frame = RoundedCornerShape(28.dp)
        val colors = MaterialTheme.colorScheme
        val top = depth(Kind.STATUS) + 56.dp
        Box(Modifier.fillMaxWidth().onGloballyPositioned { origin = it.positionInRoot() }) {
            Column {
                Box(
                    Modifier.fillMaxWidth().height(top + 264.dp)
                        .clip(frame).background(colors.surfaceContainerHighest)
                        .border(1.dp, colors.outlineVariant, frame),
                ) {
                    Box(Modifier.fillMaxSize().padding(top = top)) { MovableBar(shown, dock, placed) }
                    Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp)) {
                        BarOrOutline(shown, vertical = false, Kind.STATUS, Modifier.fillMaxWidth().height(depth(Kind.STATUS)))
                        Pills(vertical = false, Modifier.align(Alignment.CenterHorizontally)) { _, middle, last ->
                            if (Kind.STATUS in modules.on) SizeHandle(Kind.STATUS, middle, Navbar.Edge.TOP, Navbar.Edge.TOP)
                            ShowSwitch(Kind.STATUS, vertical = false, last)
                        }
                    }
                }
                if (modules.on.isNotEmpty()) Tray(shown, bar)
            }
            drag?.let { held ->
                val offset = held.pointer - origin
                val remove = held.slot.kind != null && target == null
                Column(
                    Modifier.offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                        .offset((-52).dp, (-72).dp).width(104.dp)
                        .background(if (remove) MaterialTheme.colorScheme.error else BarColors.themed.background, RoundedCornerShape(16.dp))
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Sample(shown, bar, held.slot.part, Modifier.fillMaxWidth().height(32.dp))
                    Text(
                        stringResource(if (remove) R.string.remove else held.slot.part.title),
                        color = if (remove) MaterialTheme.colorScheme.onError else BarColors.themed.foreground,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }

    @Composable
    private fun BarOrOutline(shown: BarWindow.Shown, vertical: Boolean, kind: Kind, modifier: Modifier) {
        if (kind in modules.on) {
            Strip(shown, remember(vertical) { sampleBar(vertical) }, kind, modifier)
        } else {
            val color = MaterialTheme.colorScheme.outline
            Box(modifier.dashedOutline(color, 20.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(kind.title), Modifier.rotate(if (vertical) 90f else 0f), color = color,
                    softWrap = false, overflow = TextOverflow.Visible,
                )
            }
        }
    }

    /** Room for three along a bar, each keeping its gestures as the bar turns. */
    @Composable
    private fun Pills(vertical: Boolean, modifier: Modifier, content: @Composable (first: Modifier, middle: Modifier, last: Modifier) -> Unit) {
        val length = PILL.width * 3 + PILL_GAP * 2
        Box(if (vertical) modifier.size(PILL.height, length) else modifier.size(length, PILL.height)) {
            val pill = if (vertical) Modifier.size(PILL.height, PILL.width) else Modifier.size(PILL)
            content(
                pill.align(if (vertical) Alignment.TopCenter else Alignment.CenterStart),
                pill.align(Alignment.Center),
                pill.align(if (vertical) Alignment.BottomCenter else Alignment.CenterEnd),
            )
        }
    }

    private fun naming(@StringRes sentence: Int, @StringRes title: Int) =
        wording(sentence, Wording.Lowercase(wording(title))).text(context)

    @Composable
    private fun ShowSwitch(kind: Kind, vertical: Boolean, modifier: Modifier) {
        val on = kind in modules.on
        val colors = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(18.dp)
        val slide by animateFloatAsState(if (on) 1f else -1f, label = "show")
        val track by animateColorAsState(if (on) colors.tertiary else colors.surfaceContainerHighest, label = "track")
        val edge by animateColorAsState(if (on) colors.tertiary else colors.outline, label = "edge")
        val thumb by animateColorAsState(if (on) colors.onTertiary else colors.outline, label = "thumb")
        Box(
            modifier.toggleable(on, role = Role.Switch) { save(modules.turned(kind, it)) }
                .semantics { contentDescription = naming(R.string.bar_show, kind.title) },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                (if (vertical) Modifier.size(36.dp, 64.dp) else Modifier.size(64.dp, 36.dp))
                    .background(track, shape).border(2.dp, edge, shape).padding(4.dp),
                contentAlignment = if (vertical) BiasAlignment(0f, -slide) else BiasAlignment(slide, 0f),
            ) {
                Box(Modifier.size(28.dp).background(thumb, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(if (on) R.drawable.ic_sl_tick else R.drawable.ic_sl_close), null, Modifier.size(20.dp),
                        tint = if (on) colors.tertiary else colors.surfaceContainerHighest,
                    )
                }
            }
        }
    }

    @Composable
    private fun MovableBar(shown: BarWindow.Shown, dock: Navbar.Edge, placed: Navbar.Edge) {
        val haptic = LocalHapticFeedback.current
        val depth = depth(Kind.NAVBAR)
        var area by remember { mutableStateOf<LayoutCoordinates?>(null) }
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { area = it }) {
            val centre = Offset(constraints.maxWidth / 2f, constraints.maxHeight / 2f)
            val inset = with(LocalDensity.current) { (8.dp + depth + PILL.height / 2).toPx() }
            val reach = Offset((centre.x - inset).coerceAtLeast(1f), (centre.y - inset).coerceAtLeast(1f))
            var selection by remember { mutableIntStateOf(0) }
            fun select(side: Navbar.Edge) {
                choose(side)
                selection++
            }
            val pulse = remember { Animatable(0f) }
            val motion = MaterialTheme.motionScheme
            LaunchedEffect(selection, moving != null) {
                if (selection == 0 || moving != null) {
                    pulse.snapTo(0f)
                } else {
                    pulse.snapTo(0.6f)
                    pulse.animateTo(1f, motion.fastEffectsSpec())
                    delay(350)
                    pulse.animateTo(0f, motion.slowEffectsSpec())
                }
            }
            val autoWidth = 144.dp
            val autoHeight = 64.dp
            val auto = with(LocalDensity.current) {
                val extent = Offset(autoWidth.toPx(), autoHeight.toPx()) / 2f
                Bounds(centre - extent, centre + extent)
            }
            val offset = moving?.let { it.pointer + it.gripOffset - centre }
            val destination = when {
                offset == null -> dock.normal
                position == Navbar.Edge.AUTO -> placed.normal
                else -> Offset((offset.x / reach.x).coerceIn(-1f, 1f), (offset.y / reach.y).coerceIn(-1f, 1f))
            }
            val point by animateOffsetAsState(
                destination,
                if (moving == null) motion.defaultSpatialSpec() else snap(),
                label = "navbar position",
            )
            val shift = Offset(point.x * reach.x, point.y * reach.y)
            val vertical = placed.vertical
            val width = if (vertical) depth else maxWidth - 16.dp
            val height = if (vertical) maxHeight - 16.dp else depth
            // Against the pills, on the edge's side.
            val barShift = shift + placed.normal * with(LocalDensity.current) { ((depth + PILL.height) / 2).toPx() }
            BarOrOutline(
                shown, vertical, Kind.NAVBAR,
                Modifier.align(Alignment.Center)
                    .offset { (if (vertical) barShift.copy(y = 0f) else barShift.copy(x = 0f)).round() }
                    .size(width, height),
            )
            val confirming = moving == null && pulse.value > 0f
            for (side in Navbar.Edge.entries) {
                if (side == Navbar.Edge.AUTO) continue
                if (moving == null && (!confirming || side != edge)) continue
                val edgeVertical = side.vertical
                val placeholderWidth = if (edgeVertical) depth else maxWidth - 16.dp
                val placeholderHeight = if (edgeVertical) maxHeight - 16.dp else depth
                val placeholderAlign = when (side) {
                    Navbar.Edge.LEFT -> Alignment.CenterStart
                    Navbar.Edge.RIGHT -> Alignment.CenterEnd
                    Navbar.Edge.TOP -> Alignment.TopCenter
                    else -> Alignment.BottomCenter
                }
                val edgeAlpha = when {
                    confirming -> pulse.value
                    side == position -> 0.65f
                    else -> 0.28f
                }
                Box(
                    Modifier.align(placeholderAlign).padding(8.dp)
                        .size(placeholderWidth, placeholderHeight)
                        .border(if (confirming) 4.dp else 2.dp, MaterialTheme.colorScheme.primary.copy(alpha = edgeAlpha), RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = edgeAlpha * 0.2f), RoundedCornerShape(20.dp)),
                )
            }
            Pills(vertical, Modifier.align(Alignment.Center).offset { shift.round() }) { first, middle, last ->
                ShowSwitch(Kind.NAVBAR, vertical, last)
                if (Kind.NAVBAR !in modules.on) return@Pills
                var grip by remember { mutableStateOf<LayoutCoordinates?>(null) }
                var picking by remember { mutableStateOf(false) }
                Box(
                    first.onGloballyPositioned { grip = it }
                        .semantics {
                            contentDescription = context.getString(R.string.navbar_position)
                            stateDescription = context.getString(placed.title).let {
                                if (position == Navbar.Edge.AUTO) context.getString(R.string.auto_position, it) else it
                            }
                        }
                        .clickable { picking = true }
                        .pointerInput(centre, auto, dock, reach) {
                            val dockOffset = Offset(dock.normal.x * reach.x, dock.normal.y * reach.y)
                            detectDragGestures(
                                onDragStart = {
                                    val from = grip ?: return@detectDragGestures
                                    val pointer = area?.localPositionOf(from, it) ?: return@detectDragGestures
                                    selection = 0
                                    moving = Move(pointer, centre + dockOffset - pointer, centre, auto)
                                },
                                onDragEnd = {
                                    moving?.let { select(it.edge) }
                                    moving = null
                                },
                                onDragCancel = { moving = null },
                            ) { change, delta ->
                                change.consume()
                                val from = moving ?: return@detectDragGestures
                                val next = from.copy(pointer = from.pointer + delta)
                                if (next.edge != from.edge) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                moving = next
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    MoveGrip(placed)
                    DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                        Navbar.Edge.entries.forEach { side ->
                            DropdownMenuItem(
                                text = { Text(stringResource(side.title)) },
                                trailingIcon = {
                                    if (edge == side) Icon(painterResource(R.drawable.ic_sl_check), stringResource(R.string.chosen))
                                },
                                onClick = {
                                    picking = false
                                    select(side)
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reset_position_size)) },
                            onClick = {
                                picking = false
                                applySize(Kind.NAVBAR, 100)
                                select(Navbar.Edge.BOTTOM)
                            },
                        )
                    }
                }
                SizeHandle(Kind.NAVBAR, middle, dock, placed)
            }
            if (Kind.NAVBAR !in modules.on) return@BoxWithConstraints
            if (moving != null || (confirming && edge == Navbar.Edge.AUTO)) {
                val selected = position == Navbar.Edge.AUTO
                val colors = MaterialTheme.colorScheme
                val shape = RoundedCornerShape(20.dp)
                Box(
                    Modifier.align(Alignment.Center).size(autoWidth, autoHeight)
                        .graphicsLayer {
                            if (confirming) {
                                alpha = pulse.value
                                scaleX = 0.94f + 0.12f * pulse.value
                                scaleY = scaleX
                            }
                        }
                        .background(if (selected) colors.primary else colors.surfaceContainer, shape)
                        .border(2.dp, colors.primary, shape),
                    contentAlignment = Alignment.Center,
                ) {
                    val tint = if (selected) colors.onPrimary else colors.primary
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_sl_bar_auto), null, Modifier.size(20.dp), tint = tint)
                        Text(
                            if (selected) stringResource(R.string.auto_position_shown, stringResource(placed.title))
                            else stringResource(Navbar.Edge.AUTO.title),
                            color = tint,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Pill(vertical: Boolean, color: Color, content: @Composable () -> Unit) {
        val shape = RoundedCornerShape(18.dp)
        if (vertical) {
            Column(
                Modifier.requiredSize(36.dp, 64.dp).background(color, shape),
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { content() }
        } else {
            Row(
                Modifier.requiredSize(64.dp, 36.dp).background(color, shape),
                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) { content() }
        }
    }

    @Composable
    private fun MoveGrip(side: Navbar.Edge) {
        val colors = MaterialTheme.colorScheme
        Pill(side.vertical, colors.primary) {
            val size = Modifier.size(22.dp)
            Icon(painterResource(R.drawable.ic_sl_move), null, size, tint = colors.onPrimary)
            if (position == Navbar.Edge.AUTO) {
                Icon(painterResource(R.drawable.ic_sl_bar_auto), null, size, tint = colors.onPrimary)
            } else {
                // Drawn with its bar at the bottom.
                val angle = when (side) {
                    Navbar.Edge.TOP -> 180f
                    Navbar.Edge.LEFT -> 90f
                    Navbar.Edge.RIGHT -> -90f
                    else -> 0f
                }
                Icon(painterResource(R.drawable.ic_sl_bar_edge), null, size.rotate(angle), tint = colors.onPrimary)
            }
        }
    }

    @Composable
    private fun SizeGrip(vertical: Boolean, ratio: String) {
        val colors = MaterialTheme.colorScheme
        Pill(vertical, colors.tertiary) {
            Icon(
                painterResource(R.drawable.ic_sl_vertical_resize), null,
                Modifier.size(20.dp).rotate(if (vertical) 90f else 0f), tint = colors.onTertiary,
            )
            Text(
                ratio, Modifier.clearAndSetSemantics {}, color = colors.onTertiary,
                style = MaterialTheme.typography.labelMedium, softWrap = false,
            )
        }
    }

    private fun applySize(kind: Kind, value: Int) {
        percents[kind] = value
        Navbar.setSize(context, kind, value)
        Session.current?.barsChanged()
    }

    @Composable
    private fun SizeHandle(kind: Kind, modifier: Modifier, dock: Navbar.Edge, placed: Navbar.Edge) {
        val haptic = LocalHapticFeedback.current
        val percent = percent(kind)
        var open by remember { mutableStateOf(false) }
        val ratio = "${scaleMultiplier(percent)}×"
        Box(
            modifier
                .semantics {
                    contentDescription = naming(R.string.bar_resize, kind.title)
                    stateDescription = ratio
                }
                .clickable(onClickLabel = naming(R.string.bar_edit_size, kind.title)) { open = true }
                .pointerInput(dock) {
                    val step = Navbar.SIZE_STEP
                    val pitch = 12.dp.toPx()
                    var start = percent(kind)
                    var distance = 0f
                    detectDragGestures(
                        onDragStart = {
                            start = percent(kind)
                            distance = 0f
                        },
                        onDragCancel = { percents[kind] = start },
                        onDragEnd = { if (start != percent(kind)) applySize(kind, percent(kind)) },
                    ) { change, delta ->
                        change.consume()
                        distance -= delta.x * dock.normal.x + delta.y * dock.normal.y
                        val next = ((start.toFloat() / step + distance / pitch).roundToInt() * step).coerceIn(Navbar.SIZES)
                        if (next != percent(kind)) {
                            percents[kind] = next
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            SizeGrip(placed.vertical, ratio)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    val min = scaleMultiplier(Navbar.SIZES.first)
                    val max = scaleMultiplier(Navbar.SIZES.last)
                    Text(
                        stringResource(R.string.bar_size, stringResource(kind.title), min, max),
                        style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 8.dp),
                    )
                    ScaleField(percent, Navbar.SIZES, Navbar.SIZE_STEP, { applySize(kind, it) })
                }
            }
        }
    }

    @Composable
    private fun Modifier.lift(slot: Slot): Modifier {
        var origin by remember(slot) { mutableStateOf(Offset.Zero) }
        val haptic = LocalHapticFeedback.current
        return onGloballyPositioned { origin = it.positionInRoot() }.pointerInput(slot) {
            detectDragGestures(
                onDragStart = {
                    drag = Drag(slot, origin + it)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onDragCancel = { drag = null },
                onDragEnd = {
                    val next = proposed()
                    drag = null
                    if (next != modules) save(next)
                },
            ) { change, _ ->
                change.consume()
                drag = Drag(slot, origin + change.position)
            }
        }
    }

    @Composable
    private fun Strip(shown: BarWindow.Shown, bar: Navbar.Bar, kind: Kind, modifier: Modifier) {
        val vertical = bar.vertical
        val active = drag?.slot
        val slots = slots(kind)
        val preview = proposed(kind)
        Box(
            modifier.clip(RoundedCornerShape(20.dp)).background(BarColors.themed.background)
                .onGloballyPositioned { strips[kind] = Bounds(it.positionInRoot(), it.size.toSize()) },
            contentAlignment = Alignment.Center,
        ) {
            if (preview.isEmpty()) Text(
                stringResource(R.string.drop_here), Modifier.rotate(if (vertical) 90f else 0f), color = BarColors.themed.foreground,
            )
            Cells(vertical, preview.size) { i, tile ->
                val slot = preview[i]
                // Concentric with the strip's corners.
                val frame = RoundedCornerShape(16.dp)
                val framed = tile.padding(4.dp)
                when {
                    slot == active -> Box(framed.border(2.dp, MaterialTheme.colorScheme.inversePrimary, frame))
                    slot.part == Navbar.Part.SPACER -> Box(framed.border(1.dp, moduleFrame, frame))
                    else -> Sample(shown, bar, slot.part, framed.border(1.dp, moduleFrame, frame).padding(2.dp))
                }
            }
            // Keep the touch targets still as the preview makes room.
            Cells(vertical, slots.size) { i, tile ->
                val slot = slots[i]
                key(slot) {
                    Box(
                        tile.lift(slot).semantics {
                            contentDescription = context.getString(slot.part.title)
                            customActions = buildList {
                                fun keep(on: BarModules, next: List<Slot>) = on.with(kind, next.map { it.part })
                                fun move(to: Int) = save(keep(modules, slots.toMutableList().apply { add(to, removeAt(i)) }))
                                fun offer(title: String, action: () -> Unit) = add(CustomAccessibilityAction(title) { action(); true })
                                offer(context.getString(R.string.remove)) { save(keep(modules, slots - slot)) }
                                if (i > 0) offer(context.getString(R.string.move_earlier)) { move(i - 1) }
                                if (i < slots.lastIndex) offer(context.getString(R.string.move_later)) { move(i + 1) }
                                for (other in modules.on - kind) offer(naming(R.string.bar_move_to, other.title)) {
                                    save(keep(modules, slots - slot).let { it.with(other, it.shown(other) + slot.part) })
                                }
                            }
                        },
                    )
                }
            }
        }
    }

    @Composable
    private fun Cells(vertical: Boolean, count: Int, cell: @Composable (Int, Modifier) -> Unit) {
        if (vertical) {
            Column(Modifier.fillMaxSize()) {
                repeat(count) { cell(it, Modifier.weight(1f).fillMaxWidth()) }
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                repeat(count) { cell(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }

    @Composable
    private fun Tray(shown: BarWindow.Shown, bar: Navbar.Bar) {
        val columns = 3
        Heading(stringResource(R.string.modules), stringResource(R.string.modules_note), Modifier.padding(top = 24.dp)) {
            ResetButton {
                save(modules.copy(held = BarModules.DEFAULT))
            }
        }
        val parts = modules.available()
        val into = if (Kind.NAVBAR in modules.on) Kind.NAVBAR else Kind.STATUS
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in parts.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (part in row) {
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .lift(Slot(part)).clickable { save(modules.with(into, modules.shown(into) + part)) }.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp)).background(BarColors.themed.background)) {
                                Sample(shown, bar, part, Modifier.fillMaxSize().padding(end = 16.dp))
                                Icon(
                                    painterResource(R.drawable.ic_sl_add), stringResource(R.string.add),
                                    Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).size(14.dp), tint = BarColors.themed.foreground,
                                )
                            }
                            val title = when (part) {
                                Navbar.Part.BUTTONS -> R.string.module_buttons_short
                                Navbar.Part.TEMPERATURE -> R.string.module_temperature_short
                                Navbar.Part.SIGNAL -> R.string.module_signal_short
                                Navbar.Part.BATTERY -> R.string.module_battery_short
                                else -> part.title
                            }
                            Text(stringResource(title),style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }

    @Composable
    private fun Sample(shown: BarWindow.Shown, bar: Navbar.Bar, part: Navbar.Part, modifier: Modifier) {
        BoxWithConstraints(modifier.clip(RoundedCornerShape(8.dp)).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            val (width, height) = when (part) {
                Navbar.Part.BUTTONS, Navbar.Part.TASKBAR -> if (bar.vertical) 48f to 126f else 126f to 48f
                Navbar.Part.BATTERY, Navbar.Part.SIGNAL -> 94f to 48f
                else -> 72f to 48f
            }
            val scale = minOf(constraints.maxWidth / width, constraints.maxHeight / height)
            if (part == Navbar.Part.SPACER) {
                Box(Modifier.fillMaxSize().padding(8.dp).border(1.dp, Color.Gray, RoundedCornerShape(8.dp)))
            } else if (part == Navbar.Part.TASKBAR && remember { ShortcutStore.all(context).isEmpty() }) {
                Icon(painterResource(R.drawable.ic_sl_shortcuts), null, tint = BarColors.themed.foreground)
            } else if (part == Navbar.Part.TEMPERATURE && shown.temperature == null) {
                Icon(painterResource(R.drawable.ic_sl_thermometer), null, tint = BarColors.themed.foreground)
            } else if (part == Navbar.Part.MODE && shown.pad == null) {
                Icon(painterResource(io.github.cfraz89.slipstream.R.drawable.ic_sl_dpad), null, tint = BarColors.themed.foreground)
            } else {
                CompositionLocalProvider(LocalBarScale provides scale) { shown.Module(bar, part) }
            }
        }
    }

}
