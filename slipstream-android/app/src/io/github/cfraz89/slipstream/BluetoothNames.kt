package io.github.cfraz89.slipstream

import android.content.Context
import android.util.Log
import java.util.concurrent.Executors

/** Gives paired devices the user's names for them, in Android's Bluetooth settings. */
object BluetoothNames {
    private const val TAG = "slipstream"
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "slipstream-names").apply { isDaemon = true } }

    /** Those of [devices] to rename in Android, back to their own name with no label. */
    fun due(devices: List<KnownDevice>, paired: Set<String>) = devices.filter { it.address in paired && it.label != it.alias }

    /** Those Android has dropped the names of, with their pairing. */
    fun dropped(devices: List<KnownDevice>, paired: Set<String>) = devices.filter { it.address !in paired && it.alias != null }

    /** Whatever isn't done, for want of Bluetooth or the server, is left for the next. */
    fun update(context: Context) = worker.execute {
        val paired = Profiles.bonded(context)?.mapTo(HashSet()) { it.address } ?: return@execute
        val devices = Devices.all(context)
        for (device in dropped(devices, paired)) named(context, device, null)
        for (device in due(devices, paired)) {
            if (!Shell.nameDevice(device.address, device.label)) continue
            Log.i(TAG, "${device.address} named ${device.label ?: device.name} in Android")
            named(context, device, device.label)
        }
    }

    private fun named(context: Context, device: KnownDevice, alias: String?) =
        Devices.edit(context, device.address, device.name) { it.copy(alias = alias) }
}
