@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.cfraz89.slipstream.launcher.hudText
import io.github.cfraz89.slipstream.launcher.tappable
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SHAPE = RoundedCornerShape(20.dp)
/** For gloves. */
private val ACTION_WIDTH = 68.dp
private val GAP = 4.dp
private val REVEALED = (ACTION_WIDTH + GAP) * 2
private val PEEK = 40.dp
private const val PEEK_DELAY_MS = 600L
private const val PEEK_OUT_MS = 350
private const val WAITING_ALPHA = 0.45f

private enum class Swipe { CLOSED, OPEN }

/** Home's devices: a tap does what each offers, and a swipe reveals Edit and Remove. */
@Composable
fun DeviceRows(
    tones: RemoteTones,
    rows: List<DeviceRow>,
    onEdit: (DeviceRow) -> Unit,
    onRemove: (DeviceRow) -> Unit,
    onTap: (DeviceRow, DeviceAction) -> Unit,
) {
    var lastOpened by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf<DeviceRow?>(null) }
    val peeks = rows.firstOrNull { it.kind is DeviceRow.Kind.Known }?.address
    Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        for (device in rows) key(device.address) {
            when (device.kind) {
                DeviceRow.Kind.New -> DeviceButton(tones, device, Modifier.fillMaxWidth()) { onTap(device, it) }
                is DeviceRow.Kind.Known -> SwipeableDevice(
                    tones, device,
                    peeks = device.address == peeks,
                    superseded = lastOpened != device.address,
                    onOpened = { lastOpened = device.address },
                    onEdit = { onEdit(device) },
                    onRemove = { confirming = device },
                    onTap = { onTap(device, it) },
                )
            }
        }
    }
    confirming?.let { device ->
        RemoveDeviceDialog(device.title, { confirming = null }) { onRemove(device) }
    }
}

/** Closes once [superseded] by another. */
@Composable
private fun SwipeableDevice(
    tones: RemoteTones,
    device: DeviceRow,
    peeks: Boolean,
    superseded: Boolean,
    onOpened: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onTap: (DeviceAction) -> Unit,
) {
    val density = LocalDensity.current
    val revealed = with(density) { REVEALED.toPx() }
    val swipe = remember(revealed) {
        AnchoredDraggableState(
            Swipe.CLOSED,
            DraggableAnchors {
                Swipe.CLOSED at 0f
                Swipe.OPEN at -revealed
            },
        )
    }
    val scope = rememberCoroutineScope()
    val close: () -> Unit = { scope.launch { swipe.animateTo(Swipe.CLOSED) } }
    val opened by rememberUpdatedState(onOpened)
    LaunchedEffect(swipe) {
        snapshotFlow { swipe.settledValue }.collect { if (it == Swipe.OPEN) opened() }
    }
    LaunchedEffect(superseded) {
        if (superseded && swipe.settledValue == Swipe.OPEN) swipe.animateTo(Swipe.CLOSED)
    }
    if (peeks) Peek(swipe, device.state is DeviceRow.State.Offers)

    val moved by remember(swipe) { derivedStateOf { swipe.offset != 0f } }
    val removing = device.state == DeviceRow.State.Removing
    LaunchedEffect(removing) { if (removing) swipe.animateTo(Swipe.CLOSED) }
    Box(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min)
            .graphicsLayer {
                clip = moved
                shape = SHAPE
            }
            .anchoredDraggable(swipe, Orientation.Horizontal, enabled = !removing),
    ) {
        DeviceButton(
            tones, device,
            // Narrows, so the name stays in sight.
            Modifier.layout { measurable, constraints ->
                val width = constraints.maxWidth + swipe.offset.roundToInt()
                val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                layout(width, placeable.height) { placeable.place(0, 0) }
            }
                .fillMaxHeight()
                .semantics {
                    if (!removing) {
                        customActions = listOf(
                            CustomAccessibilityAction("Edit") { onEdit(); true },
                            CustomAccessibilityAction("Remove") { onRemove(); true },
                        )
                    }
                },
        ) { if (swipe.settledValue == Swipe.OPEN) close() else onTap(it) }
        if (moved) {
            Row(
                Modifier.align(Alignment.CenterEnd).fillMaxHeight().offset { IntOffset((revealed + swipe.offset).roundToInt(), 0) },
                Arrangement.spacedBy(GAP),
            ) {
                val colors = MaterialTheme.colorScheme
                RowAction(UiR.drawable.ic_sl_edit, "Edit ${device.title}", tones.sheet, tones.onSurface) {
                    close()
                    onEdit()
                }
                RowAction(UiR.drawable.ic_sl_delete, "Remove ${device.title}", colors.errorContainer, colors.onErrorContainer) {
                    close()
                    onRemove()
                }
            }
        }
    }
}

/** Opens the row a little each time the screen opens, hinting at the swipe. */
@Composable
private fun Peek(swipe: AnchoredDraggableState<Swipe>, idle: Boolean) {
    val lifecycle = LocalLifecycleOwner.current
    val peek = with(LocalDensity.current) { PEEK.toPx() }
    val idling by rememberUpdatedState(idle)
    LaunchedEffect(swipe) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay(PEEK_DELAY_MS)
            if (!idling || swipe.offset != 0f) return@repeatOnLifecycle
            swipe.anchoredDrag {
                animate(0f, -peek, animationSpec = tween(PEEK_OUT_MS)) { offset, _ -> dragTo(offset) }
                animate(-peek, 0f, animationSpec = spring(dampingRatio = 0.6f, stiffness = 300f)) { offset, _ ->
                    dragTo(offset.coerceAtMost(0f))
                }
            }
        }
    }
}

@Composable
private fun RowAction(icon: Int, label: String, container: Color, content: Color, onClick: () -> Unit) {
    Box(
        Modifier.width(ACTION_WIDTH).fillMaxHeight().tappable(SHAPE, onClick = onClick).background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), label, Modifier.size(24.dp), tint = content)
    }
}

@Composable
private fun DeviceButton(tones: RemoteTones, device: DeviceRow, modifier: Modifier, onTap: (DeviceAction) -> Unit) {
    val offer = device.state as? DeviceRow.State.Offers
    val colors = MaterialTheme.colorScheme
    val (container, content) = when {
        offer?.action == DeviceAction.RETRY -> colors.errorContainer to colors.onErrorContainer
        device.kind == DeviceRow.Kind.New -> tones.sheet to tones.onSurface
        device.detected -> tones.primary to tones.onPrimary
        else -> tones.primaryContainer to tones.onPrimaryContainer
    }
    val background by animateColorAsState(container, label = "device")
    val busy = when (device.state) {
        DeviceRow.State.Connecting -> "Connecting"
        DeviceRow.State.Removing -> "Removing"
        is DeviceRow.State.Offers, DeviceRow.State.Waiting -> null
    }
    Row(
        modifier
            .semantics(mergeDescendants = true) {
                busy?.let { stateDescription = it }
                offer?.let { onClick(it.action.label, null) }
            }
            .then(if (offer != null) Modifier.tappable(SHAPE) { onTap(offer.action) } else Modifier.clip(SHAPE))
            .alpha(if (device.state == DeviceRow.State.Waiting) WAITING_ALPHA else 1f)
            .background(background)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(painterResource(device.icon.res), null, Modifier.size(26.dp), tint = content)
        Column(Modifier.weight(1f)) {
            Text(
                device.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = hudText(18.sp, FontWeight.SemiBold, content).copy(shadow = null),
            )
            offer?.note?.let {
                Text(it, style = hudText(14.sp, FontWeight.Normal, content).copy(shadow = null))
            }
        }
        when {
            busy != null -> LoadingIndicator(Modifier.size(36.dp), color = content)
            device.kind == DeviceRow.Kind.Known(autoconnect = true) ->
                Icon(painterResource(UiR.drawable.ic_sl_autoconnect), "Autoconnect", Modifier.size(24.dp), tint = content)
        }
    }
}
