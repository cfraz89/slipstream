package io.github.cfraz89.slipstream

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** What it takes to join a device's AP. */
class WifiDetails(val ssid: String, passphrase: String?) {
    /** Null for an open network. */
    val passphrase = passphrase?.ifEmpty { null }

    override fun equals(other: Any?) = other is WifiDetails && ssid == other.ssid && passphrase == other.passphrase

    override fun hashCode() = 31 * ssid.hashCode() + passphrase.hashCode()

    /** Logs leave the phone. */
    override fun toString() = "WifiDetails($ssid)"
}

/**
 * Each device's WiFi as last joined, by Bluetooth address. In a file of its own, as log bundles
 * list the settings, and out of Android's backups.
 */
class SavedWifi(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "wifi.json"))

    fun of(address: String): WifiDetails? = synchronized(LOCK) {
        read().optJSONObject(address.uppercase())?.let { WifiDetails(it.getString(SSID), it.optString(PASSPHRASE)) }
    }

    fun save(address: String, wifi: WifiDetails) = synchronized(LOCK) {
        if (of(address) != wifi) {
            write(read().put(address.uppercase(), JSONObject().put(SSID, wifi.ssid).put(PASSPHRASE, wifi.passphrase)))
        }
    }

    fun forget(address: String) = synchronized(LOCK) {
        val all = read()
        if (all.remove(address.uppercase()) != null) write(all)
    }

    private fun read(): JSONObject = try {
        if (file.baseFile.exists()) JSONObject(String(file.readFully())) else JSONObject()
    } catch (e: IOException) {
        Log.w(TAG, "Saved WiFi unreadable", e)
        JSONObject()
    } catch (ignored: JSONException) {
        // Its message quotes the file.
        Log.w(TAG, "Saved WiFi malformed")
        JSONObject()
    }

    private fun write(all: JSONObject) {
        try {
            val out = file.startWrite()
            try {
                out.write(all.toString().toByteArray())
                file.finishWrite(out)
            } catch (e: IOException) {
                file.failWrite(out)
                throw e
            }
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save the WiFi", e)
        }
    }

    private companion object {
        const val TAG = "slipstream"
        const val SSID = "ssid"
        const val PASSPHRASE = "passphrase"
        val LOCK = Any()
    }
}
