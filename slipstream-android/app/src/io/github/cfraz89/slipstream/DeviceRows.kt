@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.launcher.hudText
import io.github.cfraz89.slipstream.launcher.tappable

private val SHAPE = RoundedCornerShape(20.dp)
private const val WAITING_ALPHA = 0.45f

/** Home's devices by section, each a button for what it offers. */
@Composable
fun DeviceRows(tones: RemoteTones, rows: List<DeviceRow>, onTap: (DeviceRow, DeviceAction) -> Unit) {
    Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        for ((section, devices) in rows.groupBy { it.section }.toSortedMap()) {
            Text(
                section.title,
                Modifier.padding(start = 16.dp, top = 12.dp).semantics { heading() },
                style = hudText(14.sp, FontWeight.Medium, tones.onSurfaceVariant),
            )
            for (device in devices) DeviceButton(tones, device) { onTap(device, it) }
        }
    }
}

@Composable
private fun DeviceButton(tones: RemoteTones, device: DeviceRow, onTap: (DeviceAction) -> Unit) {
    val offer = device.state as? DeviceRow.State.Offers
    val colors = MaterialTheme.colorScheme
    val (container, content) = when {
        offer?.action == DeviceAction.RETRY -> colors.errorContainer to colors.onErrorContainer
        device.section == DeviceSection.AUTO && device.detected -> tones.primary to tones.onPrimary
        device.section == DeviceSection.AUTO -> tones.primaryContainer to tones.onPrimaryContainer
        else -> tones.sheet to tones.onSurface
    }
    val background by animateColorAsState(container, label = "device")
    Row(
        Modifier.fillMaxWidth()
            .then(if (offer != null) Modifier.tappable(SHAPE) { onTap(offer.action) } else Modifier.clip(SHAPE))
            .alpha(if (device.state == DeviceRow.State.Waiting) WAITING_ALPHA else 1f)
            .background(background)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) {
                if (device.state == DeviceRow.State.Connecting) stateDescription = "Connecting"
            },
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(painterResource(device.icon.res), null, Modifier.size(26.dp), tint = content)
        Column(Modifier.weight(1f)) {
            Text(
                device.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = hudText(18.sp, FontWeight.SemiBold, content).copy(shadow = null),
            )
            offer?.note?.let { Text(it, style = hudText(14.sp, FontWeight.Normal, content).copy(shadow = null)) }
        }
        when (device.state) {
            is DeviceRow.State.Offers ->
                Text(device.state.action.label, maxLines = 1, style = hudText(15.sp, FontWeight.SemiBold, content).copy(shadow = null))
            DeviceRow.State.Connecting -> LoadingIndicator(Modifier.size(36.dp), color = content)
            DeviceRow.State.Waiting -> {}
        }
    }
}
