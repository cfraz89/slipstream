package io.github.cfraz89.slipstream

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.launcher.hudText

/** The device's buttons, and what each does in [mode]. Pressed here or there, one lights. */
@Composable
fun RemoteSwitchgear(controls: Controls, mode: Mapping, tones: RemoteTones, press: RemotePress?) {
    val view = LocalView.current
    var held by remember { mutableStateOf(emptySet<Input>()) }
    val lit = held + setOfNotNull(litInput())
    val touch = press?.let {
        ButtonTouch.Press<Input> { input, down ->
            held = if (down) held + input else held - input
            if (down) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            it(input.code, down)
        }
    }
    val look = tones.callouts()
    val keys = sideKeys(controls, mode, lit, touch)
    val pad = @Composable { modifier: Modifier ->
        PadCallouts(
            controls.type.illustration, controls.labels(mode), controls.layout.pad.filterValues { it in lit }.keys, look,
            modifier, touch = touch?.named(controls.layout.pad::getValue),
        ) { if (controls.modes.size > 1) Text(mode.title.text(), style = look.more, maxLines = 1) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val labelled = maxHeight - KEY_ROW * keyRows(keys).size - GAP >= PAD_MIN
        when {
            controls.layout.pad.isEmpty() -> KeyCallouts(keys, look)
            keys.isEmpty() -> pad(Modifier.heightIn(max = PAD_MAX))
            maxWidth >= SIDE_BY_SIDE -> Row(horizontalArrangement = Arrangement.spacedBy(MODULE_GAP), verticalAlignment = Alignment.CenterVertically) {
                pad(Modifier.weight(1f).heightIn(max = PAD_MAX))
                KeyCallouts(keys, look, Modifier.weight(1f))
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                pad(Modifier.weight(1f, fill = false).heightIn(max = PAD_MAX))
                if (labelled) KeyCallouts(keys, look) else BareKeys(keys, look)
            }
        }
    }
}

/** In a row without labels, where there's no height for them. */
@Composable
private fun BareKeys(keys: List<SideKey>, look: CalloutLook) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(GAP)) {
        for (key in keys) {
            val description = "${stringResource(key.title)}: ${key.label.text.text()}"
            Box(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).touches(key.touch, Unit)) {
                KeyPicture(
                    key.mark, key.lit, look.pad,
                    Modifier.fillMaxWidth().height(KEY).semantics { contentDescription = description },
                )
            }
        }
    }
}

@Composable
private fun RemoteTones.callouts() = CalloutLook(
    PadColors(neutral, lerp(neutral, onSurface, MIDDLE), onSurface, primaryContainer, onPrimaryContainer),
    onSurfaceVariant.copy(alpha = 0.6f), onSurface, primary,
    hudText(17.sp, FontWeight.SemiBold, onSurface), hudText(15.sp, color = onSurfaceVariant),
)

/** How far the pad's middle button stands out from the rest. */
private const val MIDDLE = 0.1f
private val PAD_MAX = 280.dp
private val PAD_MIN = 160.dp
/** A row of [KeyCallouts]. */
private val KEY_ROW = 56.dp
private val KEY = 48.dp
private val GAP = 8.dp
/** From this wide, the keys go beside the pad. */
private val SIDE_BY_SIDE = 560.dp
