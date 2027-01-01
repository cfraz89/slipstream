package io.github.cfraz89.slipstream

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.launcher.hudText

/** In each profile. */
private const val KEY_LABELS = "remote_switchgear_labels"

/** The device's buttons, and what each does in [mode]. Pressed here or there, one lights. */
@Composable
fun RemoteSwitchgear(context: Context, controls: Controls, mode: Mapping, tones: RemoteTones, press: RemotePress?) {
    val view = LocalView.current
    val prefs = Profiles.prefs(context)
    val showMappings by remember(prefs) { PrefState(prefs) { prefs.getBoolean(KEY_LABELS, true) } }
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
            modifier.padding(if (showMappings) 0.dp else PAD_PADDING),
            touch = touch?.named(controls.layout.pad::getValue), showLabels = showMappings,
        )
    }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GAP),
        ) {
            if (controls.modes.size > 1) {
                Text(mode.title.text(), Modifier.weight(1f), style = look.more, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Spacer(Modifier.weight(1f))
            }
            IconToggleButton(
                checked = showMappings,
                onCheckedChange = { prefs.edit().putBoolean(KEY_LABELS, it).apply() },
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.iconToggleButtonColors(
                    containerColor = tones.neutral,
                    contentColor = tones.onSurfaceVariant,
                    checkedContentColor = tones.onPrimary,
                    checkedContainerColor = tones.primary,
                ),
            ) {
                Icon(painterResource(R.drawable.ic_sl_mapping_label), stringResource(R.string.mapping_labels))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val padHeight = if (showMappings) PAD_MAX else PAD_MAX + PAD_PADDING * 2
            val stackHeight = KEY * keys.size + GAP * (keys.size - 1)
            val bareBeside = !showMappings && maxHeight >= stackHeight && maxWidth >= padHeight + MODULE_GAP + SIDE_KEY_WIDTH
            val labelled = showMappings && maxHeight - KEY_ROW * keyRows(keys).size - GAP >= PAD_MIN
            when {
                controls.layout.pad.isEmpty() -> SideButtons(keys, look, showMappings)
                keys.isEmpty() -> pad(Modifier.heightIn(max = padHeight))
                bareBeside -> Row(horizontalArrangement = Arrangement.spacedBy(MODULE_GAP), verticalAlignment = Alignment.CenterVertically) {
                    pad(Modifier.width(padHeight).heightIn(max = padHeight))
                    Column(Modifier.width(SIDE_KEY_WIDTH), verticalArrangement = Arrangement.spacedBy(GAP)) {
                        for (key in keys) BareKey(key, look, showMappings = false, modifier = Modifier.fillMaxWidth())
                    }
                }
                showMappings && maxWidth >= SIDE_BY_SIDE -> Row(horizontalArrangement = Arrangement.spacedBy(MODULE_GAP), verticalAlignment = Alignment.CenterVertically) {
                    pad(Modifier.weight(1f).heightIn(max = padHeight))
                    SideButtons(keys, look, showMappings, Modifier.weight(1f))
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                    pad(Modifier.weight(1f, fill = false).heightIn(max = padHeight))
                    SideButtons(keys, look, labelled, showMappings = showMappings)
                }
            }
        }
    }
}

@Composable
private fun SideButtons(
    keys: List<SideKey>,
    look: CalloutLook,
    labelled: Boolean,
    modifier: Modifier = Modifier,
    showMappings: Boolean = labelled,
) {
    if (labelled) KeyCallouts(keys, look, modifier) else BareKeys(keys, look, modifier, showMappings)
}

/** In a row without labels, where there's no height for them. */
@Composable
private fun BareKeys(keys: List<SideKey>, look: CalloutLook, modifier: Modifier, showMappings: Boolean) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(GAP)) {
        for (key in keys) {
            BareKey(key, look, showMappings, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BareKey(key: SideKey, look: CalloutLook, showMappings: Boolean, modifier: Modifier) {
    val title = stringResource(key.title)
    val description = if (showMappings) "$title: ${key.label.text.text()}" else title
    Box(modifier.clip(RoundedCornerShape(16.dp)).touches(key.touch, Unit)) {
        KeyPicture(
            key.mark, key.lit, look.pad,
            Modifier.fillMaxWidth().height(KEY).semantics { contentDescription = description },
        )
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
private val PAD_PADDING = 24.dp
/** A row of [KeyCallouts]. */
private val KEY_ROW = 56.dp
private val KEY = 48.dp
private val SIDE_KEY_WIDTH = 72.dp
private val GAP = 8.dp
/** Space for the labelled pad and its labelled keys next to it. */
private val SIDE_BY_SIDE = 560.dp
