package io.github.cfraz89.slipstream

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/** Starts [ShellServer] over wireless debugging, once paired ([Pairing]). */
object ServerStarter {
    private const val TAG = "slipstream"
    private const val PREFS = "adb"
    private const val PAIRED = "paired"
    const val ADB_WIFI ="adb_wifi_enabled"
    private const val ADVERTISED_MS = 1_500L
    private const val ADVERT_STALE_MS = 5_000L
    /** adbd's classic port, reachable over loopback without a network, until a reboot. */
    const val CLASSIC_PORT = 5555
    private const val CLASSIC_WAIT_TRIES = 25
    private const val CLASSIC_WAIT_MS = 200L
    private const val DISCOVER_MS = 8_000L
    private const val RETRY_MS = 30_000L
    private const val ARRIVE_TRIES = 10
    private const val ARRIVE_MS = 300L
    private const val ADB_SETTLE_MS = 1_500L

    private var triedAt = 0L
    private val launchLock = Any()
    private val grantLock = Any()
    private var grantTriedAt: Long? = null
    private var lastRefused: Boolean? = null
    private sealed interface Start {
        data object Idle : Start
        data object Starting : Start
        data class Failed(val error: UserError, val manual: Boolean) : Start
    }

    private class NotStarted(@StringRes why: Int) : IOException(), Worded {
        override val reason = wording(why)
    }

    private var state by shared { mutableStateOf<Start>(Start.Idle) }
    val starting get() = state == Start.Starting
    val lastError get() = (state as? Start.Failed)?.error?.reason
    val manualError get() = (state as? Start.Failed)?.takeIf { it.manual }?.error

    /** [lastError] stays, for the setup issue's help. */
    fun dismissManualError() {
        (state as? Start.Failed)?.let { state = it.copy(manual = false) }
    }

    fun paired(context: Context) = context.getSharedPreferences(PREFS, 0).getBoolean(PAIRED, false)

    fun setPaired(context: Context, paired: Boolean) {
        context.getSharedPreferences(PREFS, 0).edit().putBoolean(PAIRED, paired).apply()
    }

    /**
     * USB debugging keeps adbd, and the server in its process group, running off Wi-Fi. Returns
     * false where it can't be written.
     */
    fun keepAdb(context: Context): Boolean {
        if (!canWriteSettings(context)) return false
        return try {
            Settings.Global.putInt(context.contentResolver, Settings.Global.ADB_ENABLED, 1)
            // A trusted key otherwise lapses after a week without connecting.
            Settings.Global.putLong(context.contentResolver, "adb_allowed_connection_time", 0L)
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Couldn't keep USB debugging on", e)
            false
        }
    }

    /** Null where it can't be told: Android 17 hides it from apps, so it's asked of the server. */
    fun usbDebuggingOff(context: Context): Boolean? = if (Build.VERSION.SDK_INT < 37) {
        Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 0
    } else {
        Shell.globalSetting(Settings.Global.ADB_ENABLED)?.trim()?.toIntOrNull()?.let { it == 0 }
    }

    fun listening(port: Int) = try {
        Socket().use { it.connect(InetSocketAddress(ShellServer.LOOPBACK, port), 500) }
        true
    } catch (e: IOException) {
        false
    }

    /** Android 17 hides the setting from apps, so there it's whether the phone advertises it. Blocks briefly. */
    fun wirelessDebugging(context: Context): Boolean = settingOn(context) ?: advertises(context)

    /** As [wirelessDebugging], without blocking: from the last look at the advert, which reloads when stale. */
    fun wirelessDebuggingSeen(context: Context): Loadable<Boolean> =
        settingOn(context)?.let { Loadable.Loaded(it) } ?: advert.get(context.applicationContext)

    /** Null where only the advert can tell. */
    private fun settingOn(context: Context): Boolean? = when {
        Settings.Global.getInt(context.contentResolver, ADB_WIFI, 0) != 0 -> true
        Build.VERSION.SDK_INT < 37 -> false
        else -> null
    }

    private val advert = Refreshed("slipstream-adb-advert", ADVERT_STALE_MS, SetupNews::changed, ::advertises)

    private fun advertises(context: Context) = Adb.discover(context, Adb.CONNECT, ADVERTISED_MS) != null

    /** Granted by the shell server once it has run. */
    fun canWriteSettings(context: Context) =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Developer options and wireless debugging, where [canWriteSettings]. */
    fun enableDebugging(context: Context): Boolean = try {
        Settings.Global.putInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1)
        Settings.Global.putInt(context.contentResolver, ADB_WIFI, 1)
        true
    } catch (e: SecurityException) {
        false
    }

    private enum class Trigger { SETUP, WIFI, MANUAL }

    fun ensure(context: Context) = launch(context, Trigger.SETUP)

    fun wifiAvailable(context: Context) = launch(context, Trigger.WIFI)

    fun requestStart(context: Context) = launch(context, Trigger.MANUAL)

    private fun launch(context: Context, trigger: Trigger) = synchronized(launchLock) {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        // If discovery began off Wi-Fi, let the setup check retry as soon as that attempt finishes.
        if (trigger == Trigger.WIFI) triedAt = 0L
        if (starting || !paired(app) || Server.current() != null) return
        if (trigger == Trigger.SETUP && now - triedAt < RETRY_MS) return
        triedAt = now
        state = Start.Starting
        Thread({ start(app, manual = trigger == Trigger.MANUAL) }, "slipstream-server-start").start()
    }

    /** Blocks for up to several seconds. */
    @Synchronized
    fun start(context: Context, manual: Boolean = false): Boolean {
        state = Start.Starting
        val result = Loadable.of { startNow(context) }
        state = if (result is Loadable.Failed) {
            val cause = result.error
            val reason = cause.reason() ?: Wording.Plain(cause.javaClass.simpleName)
            val error = UserError(wording(R.string.service_not_started), reason, cause)
            Log.w(TAG, error.described(context).message, cause)
            Start.Failed(error, manual)
        } else {
            Start.Idle
        }
        SetupNews.changed()
        return result is Loadable.Loaded
    }

    private fun startNow(context: Context, again: Boolean = true) {
        if (Server.get() != null) return
        if (!paired(context)) throw NotStarted(SetupIssue.NOT_PAIRED.text)
        keepAdb(context)
        val command = ShellServer.command(context.applicationInfo.sourceDir, Server.token(context))
        // The classic port may not know the key, where it was paired only for wireless debugging.
        val viaClassic = listening(CLASSIC_PORT) && try {
            Adb.shell(Adb.key(context), CLASSIC_PORT, command)
            true
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't start the server over adb's classic port: ${e.message}")
            false
        }
        if (!viaClassic) {
            var port = wirelessPort(context)
            // So restarts need no network until the next reboot.
            val classic = openClassicPort(context, port)
            port = if (classic) CLASSIC_PORT else wirelessPort(context)
            try {
                Adb.shell(Adb.key(context), port, command)
            } catch (e: IOException) {
                if (e.message?.contains("not paired") == true && port != CLASSIC_PORT) setPaired(context, false)
                throw e
            }
        }
        repeat(ARRIVE_TRIES) {
            if (Server.get() != null) {
                settingsRefused(context)
                // A first start had no grant to write it with above. Turning it on can restart adbd, and the server with it.
                if (usbDebuggingOff(context) == true && keepAdb(context)) {
                    Thread.sleep(ADB_SETTLE_MS)
                    if (Server.get() == null && again) return startNow(context, false)
                }
                return
            }
            Thread.sleep(ARRIVE_MS)
        }
        throw NotStarted(R.string.server_no_response)
    }

    private fun wirelessPort(context: Context): Int {
        // Wireless debugging goes off with each restart; once granted, it's put back. Its setting can
        // read on while Developer options is off, so both are written regardless.
        if (!enableDebugging(context) && !wirelessDebugging(context)) {
            throw NotStarted(R.string.wireless_debugging_off)
        }
        return Adb.discover(context, Adb.CONNECT, DISCOVER_MS) ?: throw NotStarted(R.string.wireless_debugging_unreachable)
    }

    /** Before the server starts, as adbd restarting takes the server with it. */
    private fun openClassicPort(context: Context, port: Int): Boolean {
        Adb.tcpip(Adb.key(context), port, CLASSIC_PORT)?.let { error ->
            Log.w(TAG, "Couldn't open adb's classic port: $error")
            if (error.contains("not paired")) {
                setPaired(context, false)
                throw NotStarted(SetupIssue.NOT_PAIRED.text)
            }
        }
        repeat(CLASSIC_WAIT_TRIES) {
            if (listening(CLASSIC_PORT)) {
                Log.i(TAG, "adb's classic port is open")
                return true
            }
            Thread.sleep(CLASSIC_WAIT_MS)
        }
        Log.w(TAG, "adb's classic port didn't open")
        return false
    }

    /** ColorOS's permission monitoring refuses the shell this [grant], and doesn't announce being lifted. Blocks. */
    fun settingsRefused(context: Context, grant: () -> Unit = { grantSettings(context) }): Boolean = synchronized(grantLock) {
        if (canWriteSettings(context)) return false
        val now = SystemClock.elapsedRealtime()
        if (grantTriedAt?.let { now - it < RETRY_MS } != true) {
            grantTriedAt = now
            grant()
            val refused = !canWriteSettings(context)
            if (refused != lastRefused) Reports.log("Secure settings ${describeSettings(context)}")
            lastRefused = refused
        }
        !canWriteSettings(context)
    }

    private fun grantSettings(context: Context) =
        Shell.setUp(context.packageName, arrayOf(Manifest.permission.WRITE_SECURE_SETTINGS), null)

    /** For the logs. May block. */
    fun describeSettings(context: Context): String {
        val usb = when (usbDebuggingOff(context)) {
            true -> "off"
            false -> "on"
            null -> "unknown"
        }
        return "${if (canWriteSettings(context)) "granted" else "not granted"}, USB debugging $usb"
    }
}
