package io.github.cfraz89.slipstream

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.ui.R

// The settings both builds' screens have: each a row showing its current value, opening its
// choices. [onChange] tells the screen to read its settings afresh.

/** Display scales offered, by name, and the densities they set; 0 is automatic. */
private val SIZES = listOf("Default", "Smaller", "Larger", "Largest")
private val DENSITIES = intArrayOf(0, 160, 240, 280)

/** Each paired device that hosts CarPlay, as name and address. */
fun pairedDevices(context: Context): List<Pair<String, String>> {
    val devices = mutableListOf<Pair<String, String>>()
    val adapter = context.getSystemService(BluetoothManager::class.java).adapter
    if (adapter?.isEnabled == true &&
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    ) {
        for (device in adapter.bondedDevices) {
            if (Bluetooth.hostsIap(device.uuids)) devices += (device.name ?: device.address) to device.address
        }
    }
    return devices
}

/** [id]'s head units as a line: their names, or what it gets without any. */
fun headUnitsSummary(context: Context, id: String): String {
    val names = Profiles.devicesOf(context, id).map { it.name }
    val default = Profiles.default(context).id == id
    return when {
        names.isEmpty() && default -> "Default, for any head unit"
        names.isEmpty() -> "No head units"
        default -> "Default · " + names.joinToString()
        else -> names.joinToString()
    }
}

/**
 * The head units that use the edited profile, picked from the paired ones and any it has that
 * have since been unpaired. Taking one from another profile moves it; leaving one out sends it
 * to the default.
 */
@Composable
fun HeadUnitsRow(onChange: () -> Unit) {
    val context = LocalContext.current
    val id = Profiles.currentId(context)
    var choosing by remember { mutableStateOf(false) }
    ListRow(
        Leading.Glyph(R.drawable.ic_sl_bluetooth), "Head units", headUnitsSummary(context, id),
        trailing = { Chevron() },
    ) { choosing = true }
    if (choosing) {
        HeadUnitsDialog(context, id) {
            choosing = false
            onChange()
        }
    }
}

@Composable
private fun HeadUnitsDialog(context: Context, id: String, onDone: () -> Unit) {
    var revision by remember { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") revision
    val assigned = Profiles.devices(context)
    val paired = remember { pairedDevices(context) }
    val units = paired.map { (name, address) -> address to name } +
        assigned.filter { d -> paired.none { it.second.equals(d.address, ignoreCase = true) } }.map { it.address to it.name }
    val profiles = Profiles.all(context)
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Head units") },
        text = {
            Column {
                if (units.isEmpty()) Text("No head units are paired yet.")
                for ((address, name) in units) {
                    val owner = assigned.firstOrNull { it.address.equals(address, ignoreCase = true) }?.profile
                    val here = owner == id
                    val elsewhere = profiles.firstOrNull { it.id == owner && !here }?.name
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .toggleable(here) { on ->
                                if (on) Profiles.assign(context, address, name, id) else Profiles.unassign(context, address)
                                revision++
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = here, onCheckedChange = null)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(name)
                            if (elsewhere != null) {
                                Text("In $elsewhere", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done") } },
    )
}

/** Whether the edited profile is the one head units without a profile use; there's always one. */
@Composable
fun DefaultRow(onChange: () -> Unit) {
    val context = LocalContext.current
    val id = Profiles.currentId(context)
    val isDefault = Profiles.default(context).id == id
    ListRow(
        Leading.Glyph(R.drawable.ic_sl_check), "Default profile", "For head units without a profile of their own",
        trailing = { RowSwitch(isDefault) }, enabled = !isDefault,
    ) {
        Profiles.setDefault(context, id)
        onChange()
    }
}

@Composable
fun OnConnectRow() {
    val context = LocalContext.current
    val app = Choices.current(context)
    val glyph = app == Previews.HOME && Choices.homeApp(context) == null
    ListRow(
        Leading.Picture(Choices.icon(context, app), tinted = glyph),
        "Home screen", Choices.name(context, app), trailing = { Chevron() },
    ) { context.startActivity(Profiles.editing(context, Intent(context, OnConnectActivity::class.java))) }
}

@Composable
fun ScaleRow(onChange: () -> Unit) {
    val context = LocalContext.current
    val density = Variant.setting(context, "density", "")
    val index = (1 until DENSITIES.size).firstOrNull { DENSITIES[it].toString() == density } ?: 0
    var choosing by remember { mutableStateOf(false) }
    ListRow(Leading.Glyph(R.drawable.ic_sl_text_size), "Scale", SIZES[index], trailing = { Chevron() }) {
        choosing = true
    }
    if (choosing) {
        ChoiceDialog("Scale on the head unit", SIZES, index, { choosing = false }) {
            Variant.prefs(context).edit()
                .putString("density", if (DENSITIES[it] == 0) "" else DENSITIES[it].toString())
                .apply()
            choosing = false
            onChange()
        }
    }
}
