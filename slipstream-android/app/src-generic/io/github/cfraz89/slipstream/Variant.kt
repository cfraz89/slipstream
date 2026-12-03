package io.github.cfraz89.slipstream

import android.app.ActivityManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.RemoteException
import android.util.Log
import android.view.KeyEvent
import android.view.Surface
import io.github.cfraz89.slipstream.aa.AndroidAuto
import java.io.File
import java.io.IOException

/** The generic build: a normal app, using Shizuku for what the platform build gets as a system app. */
object Variant {
    private const val TAG = "slipstream"

    const val PREFS = "slipstream"
    val NOTIFICATION_ICON = R.drawable.ic_sl_notify
    const val LOG_FILE = "slipstream.log"
    val REPORTER: Native.Reporter? get() = Reports.CORE
    /** Shizuku's service component is built statically. */
    const val APP_ID = "io.github.cfraz89.slipstream"

    private var logcat: java.lang.Process? = null

    /** Logs to Android/data/.../files/slipstream.log*, 40 MB in all, for reading after a ride. */
    fun prepare(context: Context) {
        Profiles.global(context).edit().putBoolean("linked", false).apply()
        val dir = context.getExternalFilesDir(null)
        if (dir == null || logcat != null) return
        try {
            logcat = ProcessBuilder(
                "logcat", "-v", "time", "-T", "1", "-f", File(dir, LOG_FILE).path,
                "-r", "4096", "-n", "9", "*:I",
            ).start()
        } catch (e: IOException) {
            Log.w(TAG, "No log file", e)
        }
    }

    fun foregroundServiceTypes() = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE

    /** Sticky: it listens until turned off. */
    fun onStartCommand(service: Service, intent: Intent?) = Service.START_STICKY

    fun onStatus(context: Context, text: String, retryable: Boolean) {
        Profiles.global(context).edit().putString("status", text).putBoolean("retryable", retryable).apply()
        PhoneRemoteActivity.status = text
        PhoneRemoteActivity.retryable = retryable
    }

    fun onLinked(context: Context, linked: Boolean) {
        Profiles.global(context).edit().putBoolean("linked", linked).apply()
    }

    private const val PHONE_REMOTE = "$APP_ID/$APP_ID.PhoneRemoteActivity"

    fun onStopRequested(context: Context) {
        SlipstreamMode.setListening(context, false)
    }

    fun openApp(context: Context): PendingIntent? = PendingIntent.getActivity(
        context, 0, Intent(context, PhoneRemoteActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    private const val STOP_GRACE_MS = 1500L

    /**
     * Kills the process after teardown, to drop the native session, listeners and network
     * requests, unless one of its screens is showing. Shizuku is unbound after the WiFi is released.
     */
    fun onServiceDestroyed(service: Service) {
        PhoneRemoteActivity.close()
        AccessoryWifi.afterShell {
            ShizukuDisplay.unbind()
            Handler(Looper.getMainLooper()).postDelayed({
                val state = ActivityManager.RunningAppProcessInfo()
                ActivityManager.getMyMemoryState(state)
                if (state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) {
                    return@postDelayed
                }
                logcat?.destroy()
                Process.killProcess(Process.myPid())
            }, STOP_GRACE_MS)
        }
    }

    fun setting(context: Context, key: String, fallback: String): String =
        prefs(context).getString(key, fallback) ?: fallback

    /** The selected profile's settings. */
    fun prefs(context: Context): SharedPreferences = Profiles.prefs(context)

    /** The user does this from settings. */
    fun makeDiscoverable(adapter: BluetoothAdapter) {}

    /** The user confirms in the system dialog. */
    fun confirmPairing(device: BluetoothDevice, intent: Intent): Boolean {
        Log.i(TAG, "Pairing request from ${device.address}; the user confirms it")
        PhoneRemoteActivity.pairing = device
        return false
    }

    /** Apps can't page; Slipstream dials the head unit's iAP service. */
    fun canPage() = false

    fun carPlayFound(device: BluetoothDevice) {
        PhoneRemoteActivity.discovered = device
    }

    /** Apps can't see the ACL link; the phone's own profiles reconnect a bonded unit. */
    fun isConnected(device: BluetoothDevice) = true

    fun connect(device: BluetoothDevice) = false

    fun disconnect(device: BluetoothDevice) {}

    fun cycleBluetooth() = ShizukuDisplay.cycleBluetooth()

    /**
     * Apps get a placeholder address; the CFMOTO checks the real one in CarPlayAvailability. Cached
     * so Android Auto works without Shizuku.
     */
    fun bluetoothAddress(context: Context, adapter: BluetoothAdapter): String? {
        rememberBluetoothAddress(context)?.let { return it }
        Log.w(TAG, "No Bluetooth address from Shizuku; the head unit gets a placeholder")
        return adapter.address
    }

    /** Blocks. */
    fun rememberBluetoothAddress(context: Context): String? {
        val read = ShizukuDisplay.bluetoothAddress()
        if (read != null) {
            Profiles.global(context).edit().putString("bluetooth_address", read).apply()
            return read
        }
        return Profiles.global(context).getString("bluetooth_address", null)
    }

    fun knowsBluetoothAddress(context: Context) = Profiles.global(context).contains("bluetooth_address")

    fun setupIssues(context: Context) = SetupIssue.of(context).map { it.text }

    /**
     * Why a session can't start: Slipstream mode needs Shizuku for the display, and the CFMOTO
     * won't answer until the real Bluetooth address has been read once.
     */
    fun blocker(context: Context): String? {
        val problem = ShizukuDisplay.problem() ?: return null
        return when {
            SlipstreamMode.isOn(context) -> problem
            knowsBluetoothAddress(context) -> null
            else -> "$problem, and Slipstream hasn't read the phone's Bluetooth address yet"
        }
    }

    /** The head unit may check it against its AP's station list. Null without Shizuku. */
    fun interfaceMac(iface: String) = ShizukuDisplay.interfaceMac(iface)

    /**
     * Joins the head unit's AP as the primary network, so the radio stays on one channel. False
     * where it can't, for a local-only request instead. Blocks.
     */
    fun joinPrimary(ssid: String, passphrase: String?) = ShizukuDisplay.joinPrimary(ssid, passphrase)

    /** A null SSID only unlocks switching. Blocks. */
    fun leavePrimary(ssid: String?) {
        ShizukuDisplay.leavePrimary(ssid)
    }

    private const val LAUNCHER = "$APP_ID/$APP_ID.launcher.HomeActivity"

    /** The phone's home isn't offered: Pixel Launcher crashes or draws nothing on a second display. */
    val ON_CONNECT = listOf(Choices.LAUNCHER)

    fun launcherIcon(context: Context): Drawable? = context.getDrawable(R.drawable.ic_launcher)

    /** Falls back to the launcher if the chosen app is uninstalled. */
    private fun appFor(context: Context): String {
        val app = Choices.current(context)
        if (app.isEmpty()) return LAUNCHER
        return try {
            context.packageManager.getPackageInfo(app.substringBefore('/'), 0)
            app
        } catch (e: PackageManager.NameNotFoundException) {
            Log.w(TAG, "$app isn't installed; the head unit gets the launcher")
            LAUNCHER
        }
    }

    /** Null without Shizuku in Slipstream mode. */
    fun openDisplay(context: Context, width: Int, height: Int, density: Int, target: Surface): Runnable? {
        if (!SlipstreamMode.isOn(context)) {
            val close = AndroidAuto.open(context, width, height, target)
            showRemote(context)
            return Runnable {
                close.run()
                hideRemote()
            }
        }
        val close = ShizukuDisplay.open(target, width, height, density, appFor(context), LAUNCHER)
        if (close == null) {
            Log.e(TAG, "No display: Shizuku isn't running or hasn't let Slipstream in")
            return null
        }
        syncRemoteButtons(context)
        showRemote(context)
        return Runnable {
            hideRemote()
            close.run()
        }
    }

    /** Long enough for a mode change to bring the display back. */
    private const val REMOTE_LINGER_MS = 500L

    /** Skipped if already open, which would close settings open over it. */
    private fun showRemote(context: Context) {
        PhoneRemoteActivity.connected = true
        if (PhoneRemoteActivity.open) return
        if (ShizukuDisplay.available()) {
            ShizukuDisplay.launchOnPhone(PHONE_REMOTE)
        } else {
            // Background activity starts may be refused; the notification opens it then.
            try {
                context.startActivity(
                    Intent(context, PhoneRemoteActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            } catch (e: RuntimeException) {
                Log.w(TAG, "Couldn't open the phone remote", e)
            }
        }
    }

    private fun hideRemote() {
        PhoneRemoteActivity.connected = false
        Handler(Looper.getMainLooper()).postDelayed(
            { if (!PhoneRemoteActivity.connected) PhoneRemoteActivity.close() }, REMOTE_LINGER_MS,
        )
    }

    /** Null without Shizuku. */
    fun openPreview(context: Context, width: Int, height: Int, density: Int, target: Surface): Runnable? =
        ShizukuDisplay.openPreview(target, width, height, density, appFor(context))

    fun touch(context: Context, viewX: Int, viewY: Int, viewWidth: Int, viewHeight: Int) =
        Touch { action, pointer, panelX, panelY ->
            if (AndroidAuto.active) {
                AndroidAuto.touch(action, pointer, panelX, panelY, viewX, viewY, viewWidth, viewHeight)
                return@Touch
            }
            val display = ShizukuDisplay.active ?: return@Touch
            try {
                display.touch(action, pointer, panelX - viewX, panelY - viewY)
            } catch (e: RemoteException) {
                Log.w(TAG, "Touch lost", e)
            }
        }

    fun topPackage() = ShizukuDisplay.topPackage()

    private const val KEYCODE_HOME = 3

    fun switchgear(context: Context, code: Int, down: Boolean) {
        if (AndroidAuto.active) AndroidAuto.key(context, code, down) else Switchgear.key(context, code, down)
    }

    /** Whether the system bar is drawn: Slipstream mode. */
    fun showsAndroid(context: Context) = SlipstreamMode.isOn(context)

    /** Blocks. */
    fun temperature(context: Context): String? =
        io.github.cfraz89.slipstream.launcher.Weather.now(context)?.let { "${it.temperature}${it.unit}" }

    fun remote(context: Context, code: Int, down: Boolean) {
        if (AndroidAuto.active) AndroidAuto.remote(code, down) else Switchgear.remote(context, code, down)
    }

    /** Home as a key would go to the phone's home on an undecorated display, so it relaunches instead. */
    fun key(context: Context, code: Int, down: Boolean) {
        when (code) {
            KEYCODE_HOME -> if (down) goHome(context)
            KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_ASSIST -> if (down) voice()
            else -> inject(code, down, 0)
        }
    }

    fun inject(code: Int, down: Boolean, meta: Int) {
        val display = ShizukuDisplay.active ?: return
        try {
            display.key(code, down, meta)
        } catch (e: RemoteException) {
            Log.w(TAG, "Key $code lost", e)
        }
    }

    /** From the remote's own input device where there is one. */
    fun remoteKey(code: Int, down: Boolean) {
        val display = ShizukuDisplay.active ?: return
        try {
            if (!display.remoteKey(code, down)) display.key(code, down, 0)
        } catch (e: RemoteException) {
            Log.w(TAG, "Key $code lost", e)
        }
    }

    fun syncRemoteButtons(context: Context) {
        val display = ShizukuDisplay.active ?: return
        try {
            display.setRemoteButtons(RemoteControl.BUTTONS.shown(context))
        } catch (e: RemoteException) {
            Log.w(TAG, "Couldn't update the remote buttons controller", e)
        }
    }

    /** From the remote buttons' controller where there is one. */
    fun remoteButton(code: Int, down: Boolean) {
        if (AndroidAuto.active) {
            AndroidAuto.remote(code, down)
            return
        }
        val display = ShizukuDisplay.active ?: return
        try {
            if (!display.remoteButton(code, down)) display.key(code, down, 0)
        } catch (e: RemoteException) {
            Log.w(TAG, "Key $code lost", e)
        }
    }

    private fun voice() {
        val display = ShizukuDisplay.active ?: return
        try {
            display.voice()
        } catch (e: RemoteException) {
            Log.w(TAG, "Voice lost", e)
        }
    }

    fun key(context: Context, code: Int) {
        key(context, code, true)
        key(context, code, false)
    }

    fun opensLauncher(context: Context) = appFor(context) == LAUNCHER

    fun openLauncher() {
        ShizukuDisplay.launch(LAUNCHER)
    }

    fun goHome(context: Context) {
        val display = ShizukuDisplay.active ?: return
        try {
            display.launch(appFor(context))
        } catch (e: RemoteException) {
            Log.w(TAG, "Home lost", e)
        }
    }
}
