package io.github.cfraz89.slipstream

import android.content.Context

/**
 * The phone's real Bluetooth address, which the CFMOTO checks in CarPlayAvailability; apps get a
 * placeholder. Cached so Android Auto works without the shell server.
 */
object BluetoothAddress {
    private const val KEY = "bluetooth_address"

    /** Blocks. Null until the shell server has read it once. */
    fun read(context: Context): String? {
        val read = Shell.bluetoothAddress() ?: return Profiles.global(context).getString(KEY, null)
        Profiles.global(context).edit().putString(KEY, read).apply()
        return read
    }

    fun known(context: Context) = Profiles.global(context).contains(KEY)
}
