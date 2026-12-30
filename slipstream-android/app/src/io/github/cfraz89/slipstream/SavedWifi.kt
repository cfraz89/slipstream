package io.github.cfraz89.slipstream

import android.content.Context
import org.json.JSONObject

/** What it takes to join a device's AP. */
class WifiDetails(val ssid: String, passphrase: String?) {
    /** Null for an open network. */
    val passphrase = passphrase?.ifEmpty { null }

    override fun equals(other: Any?) = other is WifiDetails && ssid == other.ssid && passphrase == other.passphrase

    override fun hashCode() = 31 * ssid.hashCode() + passphrase.hashCode()

    /** Logs leave the phone. */
    override fun toString() = "WifiDetails($ssid)"
}

/** Each device's WiFi as last joined, by Bluetooth address. */
class SavedWifi(context: Context) {
    private val file = PrivateJson(context, "wifi.json")

    fun of(address: String): WifiDetails? = details(file.read(), address)

    fun save(address: String, wifi: WifiDetails) = file.edit { all ->
        val changed = details(all, address) != wifi
        if (changed) all.put(address.uppercase(), JSONObject().put(SSID, wifi.ssid).put(PASSPHRASE, wifi.passphrase))
        changed
    }

    fun forget(address: String) = file.edit { it.remove(address.uppercase()) != null }

    private companion object {
        const val SSID = "ssid"
        const val PASSPHRASE = "passphrase"

        fun details(all: JSONObject, address: String): WifiDetails? =
            all.optJSONObject(address.uppercase())?.let { WifiDetails(it.getString(SSID), it.optString(PASSPHRASE)) }
    }
}

/** The phone's last real address on each network, by SSID: Android keeps a random one for each. */
class SavedMacs(context: Context) {
    private val file = PrivateJson(context, "wifi_macs.json")

    fun of(ssid: String): String? = file.read().optString(ssid).ifEmpty { null }

    fun save(ssid: String, mac: String) = file.edit { all ->
        val changed = all.optString(ssid) != mac
        if (changed) all.put(ssid, mac)
        changed
    }
}
