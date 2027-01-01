@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.launcher.hudText
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlinx.coroutines.launch

private const val WAITING_ALPHA = 0.45f

/** What a known device's sheet does. */
class DeviceEdits(
    val onAutoconnect: (DeviceRow, Boolean) -> Unit,
    val onEdit: (DeviceRow) -> Unit,
    val onRemove: (DeviceRow) -> Unit,
)

/** Home's devices: a tap does what each offers, and its menu button opens a sheet of [edits]. */
@Composable
fun DeviceRows(tones: RemoteTones, rows: List<DeviceRow>, edits: DeviceEdits, onTap: (DeviceRow, DeviceAction) -> Unit) {
    var opened by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf<DeviceRow?>(null) }
    SegmentedList(Modifier.widthIn(max = 420.dp)) {
        for (device in rows) key(device.address) {
            DeviceItem(tones, device, { opened = device.address }) { onTap(device, it) }
        }
    }
    rows.firstOrNull { it.address == opened }?.let { device ->
        DeviceSheet(
            tones, device,
            onDismiss = { opened = null },
            onAutoconnect = { edits.onAutoconnect(device, it) },
            onEdit = { edits.onEdit(device) },
            onRemove = { confirming = device },
        )
    }
    confirming?.let { device ->
        RemoveDeviceDialog(device.title, { confirming = null }) { edits.onRemove(device) }
    }
}

@Composable
private fun DeviceItem(tones: RemoteTones, device: DeviceRow, onMenu: () -> Unit, onTap: (DeviceAction) -> Unit) {
    val offer = device.state as? DeviceRow.State.Offers
    val busy = when (device.state) {
        DeviceRow.State.Connecting -> stringResource(R.string.connecting)
        DeviceRow.State.Removing -> stringResource(R.string.removing)
        is DeviceRow.State.Offers, DeviceRow.State.Waiting -> null
    }
    val tapLabel = offer?.let { stringResource(it.action.label) }
    val alpha = Modifier.alpha(if (device.state == DeviceRow.State.Waiting) WAITING_ALPHA else 1f)
    ListItem(
        onClick = { offer?.let { onTap(it.action) } },
        enabled = offer != null,
        modifier = Modifier.semantics {
            busy?.let { stateDescription = it }
            tapLabel?.let { onClick(it, null) }
        },
        leadingContent = { DeviceBadge(tones, device, alpha) },
        supportingContent = offer?.note?.let { note ->
            {
                val failed = offer.action == DeviceAction.RETRY
                Text(note.text(), style = text(14, FontWeight.Normal, if (failed) MaterialTheme.colorScheme.error else tones.onSurfaceVariant))
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (busy != null) {
                    LoadingIndicator(Modifier.size(36.dp), color = tones.primary)
                } else {
                    Row(alpha, Arrangement.spacedBy(12.dp)) {
                        if (device.detected) {
                            Icon(painterResource(UiR.drawable.ic_sl_nearby), stringResource(R.string.nearby), Modifier.size(24.dp), tint = tones.primary)
                        }
                        if (device.kind == DeviceRow.Kind.Known(autoconnect = true)) {
                            Icon(
                                painterResource(UiR.drawable.ic_sl_autoconnect), stringResource(R.string.autoconnect),
                                Modifier.size(24.dp), tint = tones.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (device.kind is DeviceRow.Kind.Known) {
                    IconButton(onMenu, Modifier.size(56.dp), enabled = device.state != DeviceRow.State.Removing) {
                        Icon(painterResource(UiR.drawable.ic_sl_more), stringResource(R.string.device_options, device.title), tint = tones.onSurface)
                    }
                }
            }
        },
        verticalAlignment = Alignment.CenterVertically,
        // The menu button has padding of its own.
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = if (device.kind is DeviceRow.Kind.Known) 0.dp else 16.dp, bottom = 8.dp),
        shapes = ListItemDefaults.segmentShapes(), colors = itemColors(tones),
    ) {
        Text(device.title, alpha, maxLines = 1, overflow = TextOverflow.Ellipsis, style = text(18, FontWeight.SemiBold, tones.onSurface))
    }
}

/** Brighter while nearby. */
@Composable
private fun DeviceBadge(tones: RemoteTones, device: DeviceRow, modifier: Modifier = Modifier) {
    val near = device.detected && device.kind is DeviceRow.Kind.Known
    val container by animateColorAsState(if (near) tones.primary else tones.primaryContainer, label = "device")
    Box(modifier.size(44.dp).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(device.icon.res), null, Modifier.size(26.dp),
            tint = if (near) tones.onPrimary else tones.onPrimaryContainer,
        )
    }
}

@Composable
private fun DeviceSheet(
    tones: RemoteTones,
    device: DeviceRow,
    onDismiss: () -> Unit,
    onAutoconnect: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun closeThen(action: () -> Unit) {
        scope.launch { sheet.hide() }.invokeOnCompletion {
            onDismiss()
            action()
        }
    }
    val autoconnect = device.kind == DeviceRow.Kind.Known(autoconnect = true)
    ModalBottomSheet(onDismiss, sheetState = sheet, containerColor = tones.surface, contentColor = tones.onSurface) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(16.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                DeviceBadge(tones, device)
                Text(
                    device.title, Modifier.semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = text(22, FontWeight.SemiBold, tones.onSurface),
                )
            }
            SegmentedList {
                ListItem(
                    checked = autoconnect,
                    onCheckedChange = onAutoconnect,
                    leadingContent = { SheetIcon(UiR.drawable.ic_sl_autoconnect, tones.onSurfaceVariant) },
                    trailingContent = {
                        Switch(
                            autoconnect, null,
                            colors = SwitchDefaults.colors(checkedThumbColor = tones.onPrimary, checkedTrackColor = tones.primary),
                        )
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    shapes = ListItemDefaults.segmentShapes(), colors = itemColors(tones),
                ) { SheetLabel(stringResource(R.string.autoconnect), tones.onSurface) }
                SheetAction(tones, UiR.drawable.ic_sl_edit, stringResource(R.string.edit), tones.onSurface) { closeThen(onEdit) }
                SheetAction(tones, UiR.drawable.ic_sl_delete, stringResource(R.string.remove), MaterialTheme.colorScheme.error) {
                    closeThen(onRemove)
                }
            }
        }
    }
}

@Composable
private fun SheetAction(tones: RemoteTones, icon: Int, label: String, color: Color, onClick: () -> Unit) = ListItem(
    onClick = onClick,
    leadingContent = { SheetIcon(icon, color) },
    verticalAlignment = Alignment.CenterVertically,
    shapes = ListItemDefaults.segmentShapes(), colors = itemColors(tones),
) { SheetLabel(label, color) }

@Composable
private fun SheetIcon(icon: Int, tint: Color) = Icon(painterResource(icon), null, Modifier.size(24.dp), tint = tint)

/** Tall enough for gloves. */
@Composable
private fun SheetLabel(label: String, color: Color) =
    Text(label, Modifier.fillMaxWidth().padding(vertical = 8.dp), style = text(18, FontWeight.Medium, color))

@Composable
private fun itemColors(tones: RemoteTones) = ListItemDefaults.colors(
    containerColor = tones.sheet, disabledContainerColor = tones.sheet, selectedContainerColor = tones.sheet,
)

@Composable
private fun text(size: Int, weight: FontWeight, color: Color) = hudText(size.sp, weight, color).copy(shadow = null)
