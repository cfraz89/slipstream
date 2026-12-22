package io.github.cfraz89.slipstream

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Rect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.window.PopupProperties
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect as Bounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.drawable.toBitmap
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.Prefs
import io.github.cfraz89.slipstream.launcher.ShortcutStore
import io.github.cfraz89.slipstream.launcher.Wallpapers
import io.github.cfraz89.slipstream.ui.R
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

class NavbarSettings(private val context: Context) {
    private class Slot(val part: Navbar.Part)
    private class Drag(val slot: Slot, val pointer: Offset)

    private var slots by mutableStateOf(Navbar.modules(context).map(::Slot))
    private var edge by mutableStateOf(Navbar.edge(context))
    private var percent by mutableIntStateOf(Navbar.size(context))
    private var on by mutableStateOf(Navbar.isOn(context))
    // Keep the smallest modules touchable while the screen preview shows the exact scale.
    private val depth get() = 48.dp + 16.dp * ((percent - Navbar.SIZES.first) / 100f)
    private data class Move(val pointer: Offset, val gripOffset: Offset, val centre: Offset, val auto: Bounds) {
        val edge get() = if (auto.contains(pointer)) Navbar.Edge.AUTO else nearestEdge(
            Offset(pointer.x / centre.x - 1f, pointer.y / centre.y - 1f),
        )
    }

    private var moving by mutableStateOf<Move?>(null)
    private var drag by mutableStateOf<Drag?>(null)
    private var strip = Bounds.Zero

    private val position get() = moving?.edge ?: edge
    private val index: Int?
        get() {
            val point = drag?.pointer ?: return null
            if (!strip.inflate(minOf(strip.height, strip.width) / 3).contains(point)) return null
            val along = if (strip.height > strip.width) (point.y - strip.top) / strip.height else (point.x - strip.left) / strip.width
            val count = if (drag?.slot in slots) slots.size else slots.size + 1
            return (along * count).toInt().coerceIn(0, count - 1)
        }

    private fun proposed(): List<Slot> {
        val held = drag?.slot ?: return slots
        val rest = (slots - held).toMutableList()
        index?.let { rest.add(it, held) }
        return rest
    }

    private fun save(next: List<Slot>) {
        slots = next
        Navbar.setModules(context, next.map { it.part })
        Session.current?.navbarChanged()
    }

    private fun choose(side: Navbar.Edge) {
        edge = side
        Navbar.setEdge(context, side)
        Session.current?.navbarChanged()
    }

    @Composable
    private fun renderer(bar: Navbar.Bar): BarWindow.Shown {
        val shown = remember {
            BarWindow.Shown(context, bar.rect, bar, HeadUnitDisplay.barsInDisplay(context), preview = true)
        }
        DisposableEffect(shown) { onDispose { shown.close() } }
        return shown
    }

    @Composable
    fun Preview(panel: Pair<Int, Int>) {
        val (w, h) = panel
        val placed = Navbar.placed(position, w, h)
        val vertical = placed.vertical
        val margin = Navbar.dockMargin(context)
        val length = ((if (vertical) h else w) - 2 * margin).coerceAtLeast(1)
        val thickness = Navbar.thicknessAt(context, percent)
        val rect = if (vertical) Rect(0, 0, thickness, length) else Rect(0, 0, length, thickness)
        val bar = Navbar.Bar(rect, vertical, Navbar.padding(context))
        val modules = proposed().map { it.part }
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
            val visible = on && modules.isNotEmpty()
            val inset = if (visible) thickness + 2 * margin else 0
            val area = Rect(0, 0, w, h).apply {
                when (placed) {
                    Navbar.Edge.LEFT -> left += inset
                    Navbar.Edge.RIGHT -> right -= inset
                    Navbar.Edge.TOP -> top += inset
                    else -> bottom -= inset
                }
            }
            HomeSketch(area, scale)
            if (visible) {
                val shown = renderer(bar)
                with(LocalDensity.current) {
                    Box(
                        Modifier.align(alignment).padding((margin * scale).toDp())
                            .size((rect.width() * scale).toDp(), (rect.height() * scale).toDp())
                            .clip(RoundedCornerShape((Navbar.corner(thickness) * scale).toDp()))
                            .background(Color(Navbar.BACKGROUND))
                            .clearAndSetSemantics { contentDescription = "Navbar preview, ${placed.title}" },
                    ) {
                        CompositionLocalProvider(LocalBarScale provides scale) { shown.NavbarContent(bar, modules) }
                    }
                }
            }
        }
    }

    /** Stand-in while the display server renders a still or the bar is being dragged. */
    @Composable
    private fun HomeSketch(area: Rect, scale: Float) {
        var revision by remember { mutableIntStateOf(0) }
        DisposableEffect(context) {
            val prefs = Profiles.prefs(context)
            val changed: () -> Unit = { revision++ }
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> changed() }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            ShortcutStore.listeners += changed
            onDispose {
                prefs.unregisterOnSharedPreferenceChangeListener(listener)
                ShortcutStore.listeners -= changed
            }
        }
        val wallpaper = remember(revision) { Wallpapers.choice(context) }
        WallpaperThumb(context, wallpaper, Modifier.fillMaxSize())
        val sides = remember(revision) { List(Prefs.SIDES) { Prefs.side(context, it) } }
        val layout = remember(revision) { Prefs.splitLayout(context) }
        val favourites = remember(revision) { ShortcutStore.all(context).take(4) }
        val pm = context.packageManager
        with(LocalDensity.current) {
            for (side in HomeBars.split(area, sides, 0, layout)) {
                val r = side.rect
                if (r.isEmpty) continue
                val icon = Prefs.panel(side.value)?.icon ?: R.drawable.ic_sl_apps
                val apps = if (side.value == Prefs.SHORTCUTS) favourites.map { it.packageName } else listOfNotNull(side.app)
                val icons = remember(apps) {
                    apps.mapNotNull { runCatching { pm.getApplicationIcon(it).toBitmap(48, 48).asImageBitmap() }.getOrNull() }
                }
                Box(
                    Modifier.offset((r.left * scale).toDp(), (r.top * scale).toDp())
                        .size((r.width() * scale).toDp(), (r.height() * scale).toDp())
                        .padding(2.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.44f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (icons.isEmpty()) {
                        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = Color.White)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.Center) {
                            icons.forEach { Image(it, null, Modifier.padding(2.dp).size(16.dp)) }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun Editor(panel: Pair<Int, Int>) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val viewport = maxHeight.coerceAtLeast(396.dp)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).height(viewport)) {
                Visibility(on) {
                    on = it
                    Navbar.setOn(context, it)
                    Session.current?.navbarChanged()
                }
                if (on) Workspace(panel)
            }
        }
    }

    @Composable
    private fun Workspace(panel: Pair<Int, Int>) {
        val placed = Navbar.placed(position, panel.first, panel.second)
        val dock = Navbar.placed(edge, panel.first, panel.second)
        val bar = remember(placed.vertical) {
            val rect = if (placed.vertical) Rect(0, 0, 48, 600) else Rect(0, 0, 600, 48)
            Navbar.Bar(rect, placed.vertical, 2)
        }
        val shown = renderer(bar)
        var origin by remember { mutableStateOf(Offset.Zero) }
        val frame = RoundedCornerShape(24.dp)
        val colors = MaterialTheme.colorScheme
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp)
                .clip(frame).background(colors.surfaceContainerHighest)
                .border(1.dp, colors.outlineVariant, frame)
                .onGloballyPositioned { origin = it.positionInRoot() },
        ) {
            val inset = depth + 56.dp
            val available = if (dock.vertical) maxWidth - inset else maxWidth
            val padding = when (dock) {
                Navbar.Edge.LEFT -> PaddingValues(start = inset)
                Navbar.Edge.RIGHT -> PaddingValues(end = inset)
                Navbar.Edge.TOP -> PaddingValues(top = inset)
                else -> PaddingValues(bottom = inset)
            }
            Column(
                Modifier.fillMaxSize().padding(padding).alpha(if (moving == null) 1f else 0.3f)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Tray(shown, bar, if (available < 320.dp) 2 else 3)
                HeadingNote("Drag modules onto the bar, along it or off it")
            }
            MovableBar(shown, bar, dock, placed)
            drag?.let { held ->
                val offset = held.pointer - origin
                val remove = held.slot in slots && index == null
                Column(
                    Modifier.offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                        .offset((-52).dp, (-72).dp).width(104.dp)
                        .background(if (remove) MaterialTheme.colorScheme.error else Color(Navbar.BACKGROUND), RoundedCornerShape(16.dp))
                        .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Sample(shown, bar, held.slot.part, Modifier.fillMaxWidth().height(32.dp))
                    Text(if (remove) "Remove" else held.slot.part.title, color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }

    @Composable
    private fun MovableBar(shown: BarWindow.Shown, bar: Navbar.Bar, dock: Navbar.Edge, placed: Navbar.Edge) {
        val haptic = LocalHapticFeedback.current
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val centre = Offset(constraints.maxWidth / 2f, constraints.maxHeight / 2f)
            val grip = with(LocalDensity.current) { (depth + 32.dp).toPx() }
            val reach = Offset((centre.x - grip).coerceAtLeast(1f), (centre.y - grip).coerceAtLeast(1f))
            var selection by remember { mutableIntStateOf(0) }
            fun select(side: Navbar.Edge) {
                choose(side)
                selection++
            }
            val pulse = remember { Animatable(0f) }
            LaunchedEffect(selection, moving != null) {
                if (selection == 0 || moving != null) {
                    pulse.snapTo(0f)
                } else {
                    pulse.snapTo(0.6f)
                    pulse.animateTo(1f, tween(150))
                    pulse.animateTo(0f, tween(350, delayMillis = 350))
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
                if (moving == null) spring(dampingRatio = 1f) else snap(),
                label = "navbar position",
            )
            val handle = centre + Offset(point.x * reach.x, point.y * reach.y)
            val half = with(LocalDensity.current) { depth.toPx() / 2 }
            val mid = handle + placed.normal * (grip - half - with(LocalDensity.current) { 8.dp.toPx() })
            val vertical = bar.vertical
            val width = if (vertical) depth else maxWidth - 16.dp
            val height = if (vertical) maxHeight - 16.dp else depth
            val corner = with(LocalDensity.current) {
                Offset(
                    if (vertical) mid.x - half else 8.dp.toPx(),
                    if (vertical) 8.dp.toPx() else mid.y - half,
                ).round()
            }
            Strip(shown, bar, Modifier.offset { corner }.size(width, height))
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
            val handleHalf = with(LocalDensity.current) {
                if (vertical) Offset(24.dp.toPx(), 32.dp.toPx()) else Offset(32.dp.toPx(), 24.dp.toPx())
            }
            val gap = with(LocalDensity.current) { 36.dp.toPx() }
            val along = if (vertical) Offset(0f, gap) else Offset(gap, 0f)
            val target = if (vertical) Modifier.size(48.dp, 64.dp) else Modifier.size(64.dp, 48.dp)
            val gripOrigin by rememberUpdatedState(handle - along - handleHalf)
            var picking by remember { mutableStateOf(false) }
            Box(
                Modifier.offset { (handle - along - handleHalf).round() }.then(target)
                    .semantics {
                        contentDescription = "Navbar position"
                        stateDescription = if (position == Navbar.Edge.AUTO) "Auto, ${placed.title}" else position.title
                    }
                    .clickable { picking = true }
                    .pointerInput(centre, auto, dock, reach) {
                        val dockOffset = Offset(dock.normal.x * reach.x, dock.normal.y * reach.y)
                        detectDragGestures(
                            onDragStart = {
                                selection = 0
                                val pointer = gripOrigin + it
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
                Grip(placed, resize = false)
                DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                    Navbar.Edge.entries.forEach { side ->
                        DropdownMenuItem(
                            text = { Text(side.title) },
                            trailingIcon = {
                                if (edge == side) Icon(painterResource(R.drawable.ic_sl_check), "Selected")
                            },
                            onClick = {
                                picking = false
                                select(side)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Reset position and size") },
                        onClick = {
                            picking = false
                            percent = 100
                            Navbar.setSize(context, percent)
                            select(Navbar.Edge.BOTTOM)
                        },
                    )
                }
            }
            SizeHandle(Modifier.offset { (handle + along - handleHalf).round() }.then(target), dock, placed)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ic_sl_bar_auto), null, Modifier.size(20.dp), tint = tint)
                        Text(
                            if (selected) "Auto · ${placed.title}" else Navbar.Edge.AUTO.title,
                            color = tint,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Grip(side: Navbar.Edge, resize: Boolean) {
        val rotation = when (side) {
            Navbar.Edge.TOP -> 180f
            Navbar.Edge.LEFT -> 90f
            Navbar.Edge.RIGHT -> -90f
            else -> 0f
        }
        val colors = MaterialTheme.colorScheme
        val tint = if (resize) colors.onTertiary else colors.onPrimary
        Row(
            Modifier.rotate(rotation).requiredSize(64.dp, 36.dp)
                .background(if (resize) colors.tertiary else colors.primary, RoundedCornerShape(18.dp)),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_sl_drag), null, Modifier.size(20.dp), tint = tint)
            val auto = !resize && position == Navbar.Edge.AUTO
            val icon = when {
                resize -> R.drawable.ic_sl_vertical_resize
                auto -> R.drawable.ic_sl_bar_auto
                else -> R.drawable.ic_sl_bar_edge
            }
            Icon(painterResource(icon), null, Modifier.size(20.dp).rotate(if (auto) -rotation else 0f), tint = tint)
        }
    }

    private fun applySize(value: Int) {
        percent = value
        Navbar.setSize(context, value)
        Session.current?.navbarChanged()
    }

    @Composable
    private fun SizeHandle(modifier: Modifier, dock: Navbar.Edge, placed: Navbar.Edge) {
        val haptic = LocalHapticFeedback.current
        var open by remember { mutableStateOf(false) }
        var dragging by remember { mutableStateOf(false) }
        val ratio = "${scaleMultiplier(percent)}×"
        Box(
            modifier
                .semantics {
                    contentDescription = "Resize navbar"
                    stateDescription = ratio
                }
                .clickable(onClickLabel = "Edit navbar size") { open = true }
                .pointerInput(dock) {
                    val step = Navbar.SIZE_STEP
                    val pitch = 12.dp.toPx()
                    var start = percent
                    var distance = 0f
                    detectDragGestures(
                        onDragStart = {
                            start = percent
                            distance = 0f
                            dragging = true
                            open = true
                        },
                        onDragCancel = {
                            percent = start
                            dragging = false
                            open = false
                        },
                        onDragEnd = {
                            dragging = false
                            if (start != percent) applySize(percent)
                            else open = true
                        },
                    ) { change, delta ->
                        change.consume()
                        distance -= delta.x * dock.normal.x + delta.y * dock.normal.y
                        val next = ((start.toFloat() / step + distance / pitch).roundToInt() * step).coerceIn(Navbar.SIZES)
                        if (next != percent) {
                            percent = next
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Grip(placed, resize = true)
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = !dragging),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    val min = scaleMultiplier(Navbar.SIZES.first)
                    val max = scaleMultiplier(Navbar.SIZES.last)
                    Text("Navbar size · $min–${max}×", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 8.dp))
                    key(if (dragging) percent else null) {
                        ScaleField(percent, Navbar.SIZES, Navbar.SIZE_STEP, { next ->
                            percent = next
                            Navbar.setSize(context, next)
                            Session.current?.navbarChanged()
                        })
                    }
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
                    if (next != slots) save(next)
                },
            ) { change, _ ->
                change.consume()
                drag = Drag(slot, origin + change.position)
            }
        }
    }

    @Composable
    private fun Strip(shown: BarWindow.Shown, bar: Navbar.Bar, modifier: Modifier) {
        val vertical = bar.vertical
        val active = drag?.slot
        val preview = proposed()
        Box(
            modifier.clip(RoundedCornerShape(20.dp)).background(Color(Navbar.BACKGROUND))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                .onGloballyPositioned { strip = Bounds(it.positionInRoot(), it.size.toSize()) },
            contentAlignment = Alignment.Center,
        ) {
            if (preview.isEmpty()) Text("Drop here", Modifier.rotate(if (vertical) 90f else 0f), color = Color.White)
            Cells(vertical, preview.size) { i, tile ->
                val slot = preview[i]
                if (slot == active) {
                    Box(tile.padding(2.dp).border(2.dp, MaterialTheme.colorScheme.inversePrimary, RoundedCornerShape(12.dp)))
                } else {
                    Sample(shown, bar, slot.part, tile)
                }
            }
            // Keep the touch targets still as the preview makes room.
            Cells(vertical, slots.size) { i, tile ->
                val slot = slots[i]
                key(slot) {
                    Box(
                        tile.lift(slot).semantics {
                            contentDescription = slot.part.title
                            customActions = buildList {
                                add(CustomAccessibilityAction("Remove") { save(slots - slot); true })
                                fun move(to: Int) = save(slots.toMutableList().apply { add(to, removeAt(i)) })
                                if (i > 0) add(CustomAccessibilityAction("Move earlier") { move(i - 1); true })
                                if (i < slots.lastIndex) add(CustomAccessibilityAction("Move later") { move(i + 1); true })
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
    private fun Tray(shown: BarWindow.Shown, bar: Navbar.Bar, columns: Int) {
        Heading("Modules") {
            ResetButton { save(Navbar.DEFAULT_MODULES.filter { it.offered(context) }.map(::Slot)) }
        }
        val parts = Navbar.Part.entries.filter { part ->
            part.offered(context) && (part == Navbar.Part.SPACER || slots.none { it.part == part })
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (row in parts.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (part in row) {
                        val slot = remember(part, slots) { Slot(part) }
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .lift(slot).clickable { save(slots + slot) }.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(Navbar.BACKGROUND))) {
                                Sample(shown, bar, part, Modifier.fillMaxSize().padding(end = 16.dp))
                                Icon(
                                    painterResource(R.drawable.ic_sl_add), "Add",
                                    Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).size(14.dp), tint = Color.White,
                                )
                            }
                            val title = when (part) {
                                Navbar.Part.BUTTONS -> "Navigation"
                                Navbar.Part.TEMPERATURE -> "Temperature"
                                Navbar.Part.SIGNAL -> "Signal"
                                Navbar.Part.BATTERY -> "Battery"
                                else -> part.title
                            }
                            Text(title, style = MaterialTheme.typography.labelMedium)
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
                Box(Modifier.fillMaxSize().padding(6.dp).border(1.dp, Color.Gray, RoundedCornerShape(8.dp)))
            } else if (part == Navbar.Part.TASKBAR && remember { ShortcutStore.all(context).isEmpty() }) {
                Icon(painterResource(R.drawable.ic_sl_shortcuts), null, tint = Color.White)
            } else if (part == Navbar.Part.TEMPERATURE && shown.temperature == null) {
                Icon(painterResource(R.drawable.ic_sl_thermometer), null, tint = Color.White)
            } else {
                CompositionLocalProvider(LocalBarScale provides scale) { shown.Module(bar, part) }
            }
        }
    }
    @Composable
    private fun Visibility(on: Boolean, toggle: (Boolean) -> Unit) {
        var ignores by remember { mutableStateOf(Navbar.ignoresImmersive(context)) }
        SectionCard(MaterialTheme.colorScheme.surfaceContainer, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            ListItem(
                checked = on,
                onCheckedChange = toggle,
                trailingContent = { RowSwitch(on) },
                colors = ListItemDefaults.onCard(),
            ) { Text("Show navbar") }
            if (on) ListItem(
                checked = ignores,
                onCheckedChange = {
                    ignores = it
                    Navbar.setIgnoresImmersive(context, it)
                    Session.current?.navbarChanged()
                },
                trailingContent = { RowSwitch(ignores) },
                colors = ListItemDefaults.onCard(),
            ) { Text("Show in fullscreen") }
        }
    }

}
