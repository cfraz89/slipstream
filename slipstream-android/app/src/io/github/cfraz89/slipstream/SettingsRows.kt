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

/** Display scales offered, as percentages of the automatic density. */
private val SCALES = listOf(75, 90, 100, 115, 130, 150, 175)
/** System bar heights offered, as percentages of its usual height. */
private val BAR_SIZES = listOf(75, 100, 125, 150, 200)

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

/** [id]'s head units, a line each; for the default, that it's the default. */
fun headUnitsSummary(context: Context, id: String): String {
    if (Profiles.default(context).id == id) return "Default"
    return Profiles.devicesOf(context, id).joinToString("\n") { it.name }.ifEmpty { "No head units" }
}

/**
 * The head units that use the edited profile, picked from the paired ones and any it has that
 * have since been unpaired. Taking one from another profile moves it; leaving one out sends it
 * to the default. Not for the default itself, which takes every head unit without a profile.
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
                    val elsewhere = if (here) null else profiles.firstOrNull { it.id == owner }?.name ?: Profiles.default(context).name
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
                                Text("Using $elsewhere", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done") } },
    )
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

/** The head unit display's scale; an older absolute density shows as Custom until one's picked. */
@Composable
fun ScaleRow(onChange: () -> Unit) {
    val context = LocalContext.current
    val custom = Variant.setting(context, ScreenStream.KEY_SCALE, "").isEmpty() &&
        Variant.setting(context, ScreenStream.KEY_DENSITY, "").isNotEmpty()
    PercentRow(R.drawable.ic_sl_text_size, "Scale", "Scale on the head unit", ScreenStream.KEY_SCALE, SCALES, if (custom) "Custom" else null) {
        Variant.prefs(context).edit().remove(ScreenStream.KEY_DENSITY).apply()
        onChange()
    }
}

/** The system bar's height. */
@Composable
fun BarSizeRow(onChange: () -> Unit) {
    PercentRow(R.drawable.ic_sl_screen, "Height", "System bar height", SystemBar.KEY_SIZE, BAR_SIZES, null) {
        Session.current?.systemBarChanged()
        onChange()
    }
}

/** A percentage setting under [key], 100 unless set, picked from [options]; [shown] in place of the value. */
@Composable
private fun PercentRow(icon: Int, title: String, dialogTitle: String, key: String, options: List<Int>, shown: String?, onPicked: () -> Unit) {
    val context = LocalContext.current
    val value = Variant.setting(context, key, "100").toIntOrNull() ?: 100
    var choosing by remember { mutableStateOf(false) }
    ListRow(Leading.Glyph(icon), title, shown ?: "$value%", trailing = { Chevron() }) { choosing = true }
    if (choosing) {
        ChoiceDialog(dialogTitle, options.map { "$it%" }, if (shown != null) -1 else options.indexOf(value), { choosing = false }) {
            Variant.prefs(context).edit().putString(key, options[it].toString()).apply()
            choosing = false
            onPicked()
        }
    }
}
