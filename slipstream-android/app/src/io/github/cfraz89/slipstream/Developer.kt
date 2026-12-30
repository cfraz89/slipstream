@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import io.github.cfraz89.slipstream.ui.R as UiR

/** Settings for working on Slipstream, in local builds alone. */
object Developer {
    /** As the Justfile names them: 0.10.0-local, or 0.10.0-local-branch. */
    private val LOCAL = Regex(""".*-local(-.*)?""")

    fun isLocal(version: String) = LOCAL.matches(version)

    fun available(context: Context) = isLocal(Updates.installed(context))
}

private val ARROWS = setOf(Input.UP, Input.DOWN, Input.LEFT, Input.RIGHT, Input.SELECT)
private val TURNS = setOf(Input.UP, Input.DOWN, Input.SELECT)
private val KEYS = setOf(Input.BACK, Input.HOME, Input.VOICE)

private fun overriding(type: SwitchgearType) = DeviceSwitchgear.Known(type, DeviceSwitchgear.By.OVERRIDE)

/** Switchgear to treat a device as having. */
enum class SwitchgearOverride(val title: String, val switchgear: DeviceSwitchgear) {
    CFMOTO("CFMoto pad", overriding(SwitchgearType.CfmotoPad)),
    DPAD("D-pad with keys", overriding(SwitchgearType.DPad(ARROWS + KEYS))),
    DPAD_ALONE("D-pad alone", overriding(SwitchgearType.DPad(ARROWS))),
    DIAL("Dial with keys", overriding(SwitchgearType.Dial(TURNS + KEYS))),
    DIAL_ALONE("Dial alone", overriding(SwitchgearType.Dial(TURNS))),
    TOUCHSCREEN("Touchscreen only", DeviceSwitchgear.None),
}

/** Each of [devices]' [SwitchgearOverride]. */
@Composable
fun SwitchgearOverrides(context: Context, devices: List<KnownDevice>) {
    if (devices.isEmpty()) return NoDevices()
    Heading("Switchgear override", Modifier)
    HeadingNote("Press its buttons with the phone remote's Switchgear module")
    SegmentedList { for (device in devices) OverrideRow(context, device) }
}

@Composable
private fun OverrideRow(context: Context, device: KnownDevice) {
    var chosen by remember { mutableStateOf(Mappings.override(context, device.address)) }
    var open by remember { mutableStateOf(false) }
    Box {
        ListItem(
            onClick = { open = true },
            leadingContent = { GlyphBadge(device.shownIcon.res, muted = !device.enabled) },
            supportingContent = { Text(chosen.title) },
            trailingContent = { Icon(painterResource(UiR.drawable.ic_sl_expand), null) },
            shapes = ListItemDefaults.segmentShapes(),
            colors = ListItemDefaults.segmentColors(),
        ) { Text(device.title) }
        DropdownMenu(open, { open = false }) {
            for (choice in listOf(null) + SwitchgearOverride.entries) DropdownMenuItem(
                text = { Text(choice.title) },
                trailingIcon = if (choice != chosen) null else ({ Icon(painterResource(UiR.drawable.ic_sl_check), "Chosen") }),
                onClick = {
                    open = false
                    chosen = choice
                    Mappings.setOverride(context, device.address, choice)
                    Dash.readControls(context)
                },
            )
        }
    }
}

private val SwitchgearOverride?.title get() = this?.title ?: "Off"
