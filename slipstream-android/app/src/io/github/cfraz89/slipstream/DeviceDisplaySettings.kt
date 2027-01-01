@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream

import android.content.Context
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.aa.AaPicture
import io.github.cfraz89.slipstream.ui.R as UiR
import androidx.compose.ui.text.style.TextAlign
import kotlin.coroutines.resume
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

private const val SETTLE_MS = SCALE_SETTLE_MS
private const val LIVE_INTERVAL_MS = 1_500L
private const val LIVE_TIMEOUT_MS = 2_000L
private const val LIVE_STILL_SCALE = 0.5f
private val PREVIEW_MAX_HEIGHT = 360.dp

/** [device]'s scale in the app [picked], or by default for null, and its video insets. */
@Composable
fun DeviceDisplaySettings(context: Context, device: KnownDevice, picked: String?, onPick: (String?) -> Unit) {
    val address = device.address
    val profileId = (Profiles.profileOf(context, address) ?: Profiles.default(context)).id
    val profile = remember(profileId) { ProfileContext(context, profileId) }
    val prefs = Profiles.global(context)
    val default by remember(address) { PrefState(prefs) { ScreenStream.scale(context, address) } }
    val scales by remember(address) { PrefState(prefs) { AppOverrides.scales(context, address) } }
    val app = picked?.takeIf { it in scales && SlipstreamMode.isOn(profile) }
    fun rescale(app: String, to: Int?) = AppOverrides.edit(context, address, app) { it.copy(scale = to) }

    Heading(stringResource(R.string.scale), Modifier.padding(bottom = 8.dp))
    if (SlipstreamMode.isOn(profile)) PlacePicker(context, scales.keys, app, onPick) { added ->
        if (added !in scales) rescale(added, default)
        onPick(added)
    }
    SegmentedList(Modifier.padding(top = 8.dp)) {
        key(app) {
            if (app == null) DefaultScale(context, profile, profileId, device, default) else {
                ScaleSegment(scales.getValue(app)) { rescale(app, it) }
                RemoveRow(stringResource(R.string.mapping_remove, Taskbar.label(context, app)), null) { rescale(app, null) }
            }
        }
    }
    SegmentedList(Modifier.padding(top = 24.dp)) { VideoInsetsRow(address) {} }
}

@Composable
private fun ScaleSegment(scale: Int, onChange: (Int) -> Unit) = Box(Modifier.segment().padding(16.dp), Alignment.Center) {
    ScaleField(scale, DeviceScale.RANGE, DeviceScale.STEP, onChange)
}

/** Previewed at [device]'s screen size. */
@Composable
private fun DefaultScale(context: Context, profile: Context, profileId: String, device: KnownDevice, scale: Int) {
    val address = device.address
    val live = PhoneRemoteActivity.connected && address.equals(Profiles.activeDeviceAddress(), ignoreCase = true)
    ScalePreview(context, profile, profileId, device, scale, live)
    ScaleSegment(scale) { DeviceScale.change(context, address, it) }

    val density = ScreenStream.density(context, address, scale)
    val noKeyboard = !SlipstreamMode.isOn(profile) &&
        device.screen?.let { (width, height) -> !AaPicture.of(width, height).hasKeyboard(density) } == true
    if (noKeyboard) {
        ListItem(
            leadingContent = {
                Icon(
                    painterResource(UiR.drawable.ic_sl_warning), stringResource(R.string.warning),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            },
            shapes = ListItemDefaults.segmentShapes(),
            colors = ListItemDefaults.segmentColors(),
        ) { Text(stringResource(R.string.scale_no_keyboard)) }
    }
}

/** Taken at [scale] off the device; from its stream while it's [live]. */
@Composable
private fun ScalePreview(context: Context, profile: Context, profileId: String, device: KnownDevice, scale: Int, live: Boolean) {
    val slipstream = SlipstreamMode.isOn(profile)
    val panel = device.screen
    val note = when {
        live -> null
        !slipstream -> stringResource(R.string.scale_next_connection)
        panel == null -> stringResource(R.string.scale_preview_connected, device.title)
        PhoneRemoteActivity.connected -> stringResource(R.string.scale_preview_ended)
        else -> null
    }
    var still by remember { mutableStateOf<Bitmap?>(null) }
    var taking by remember { mutableStateOf(false) }
    if (live) {
        LaunchedEffect(Unit) {
            while (true) {
                streamStill()?.let { still = it }
                delay(LIVE_INTERVAL_MS)
            }
        }
    } else if (panel != null && note == null) {
        LaunchedEffect(scale) {
            delay(SETTLE_MS)
            taking = true
            withContext(DisplayStills.dispatcher) { DisplayStills.atScale(profile, profileId, panel, scale) }?.let { still = it }
            taking = false
        }
    }
    val shape = still?.takeIf { live }?.let { it.width to it.height } ?: panel
    if (shape != null && (live || note == null)) {
        Box(Modifier.segment().padding(16.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .heightIn(max = PREVIEW_MAX_HEIGHT)
                    .aspectRatio(shape.first / shape.second.toFloat(), matchHeightConstraintsFirst = shape.second > shape.first)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                still?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                if (taking) LoadingIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    note?.let {
        Text(
            it,
            Modifier.segment().padding(16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** The device's screen as streamed; null if the stream doesn't answer. */
private suspend fun streamStill(): Bitmap? = withTimeoutOrNull(LIVE_TIMEOUT_MS) {
    suspendCancellableCoroutine { done ->
        val stream = ScreenStream.current
        if (stream == null) done.resume(null) else stream.captureScreen(LIVE_STILL_SCALE) { if (done.isActive) done.resume(it) }
    }
}
