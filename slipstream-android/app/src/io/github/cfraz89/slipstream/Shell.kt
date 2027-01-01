package io.github.cfraz89.slipstream

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.util.Log
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException

/** Client for [DisplayService], served as shell by [ShellServer]. */
object Shell {
    private const val TAG = "slipstream"
    private val MAC = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")

    /** Set while a display is up. */
    @Volatile var active: IDisplayService? = null

    @Volatile var displayId: Int? = null
        private set

    /** On the display. Null without one, or before the server has said. */
    var seen by shared { mutableStateOf<Seen?>(null) }
        private set

    @Volatile private var seenListener: SeenListener? = null

    private class SeenListener : ISeenListener.Stub() {
        override fun seen(top: String?, covered: Boolean, immersive: Boolean, recent: Array<String>) {
            // A call may be on its way as the display closes.
            synchronized(Shell) { if (seenListener === this) seen = Seen(top, covered, immersive, recent.toList()) }
        }
    }

    private fun watchSeen(service: IDisplayService, on: Boolean) {
        val listener = if (on) SeenListener() else null
        synchronized(this) {
            seenListener = listener
            seen = null
        }
        try {
            service.watchSeen(listener)
        } catch (e: RemoteException) {
            Log.i(TAG, "No server to say what's on the display: ${e.message}")
        }
    }

    /**
     * Blocks. Apps lay out within [apps], relative to the display, null for all of it. Those
     * hiding the system bars fill [immersive], if any.
     */
    fun setApps(apps: Rect?, home: ComponentName, immersive: Rect? = null) {
        fun Rect?.edges() = this?.run { intArrayOf(left, top, right, bottom) } ?: IntArray(0)
        try {
            active?.setApps(apps.edges(), home.flattenToString(), immersive.edges())
        } catch (ignored: RemoteException) {
        }
    }

    /** Blocks. Apps' densities on the display, by package; the rest have the display's. */
    fun setAppDensities(densities: Map<String, Int>) {
        try {
            active?.setAppDensities(densities.keys.toTypedArray(), densities.values.toIntArray())
        } catch (e: RemoteException) {
            Log.w(TAG, "Apps stay at the display's scale", e)
        }
    }

    /** The server's part of a stream's log line; null without a display. */
    fun workload(): String? = try {
        active?.workload()
    } catch (e: RemoteException) {
        null
    }

    /** Waits a few seconds for the server where it's unknown, except on the main thread. */
    fun available(): Boolean =
        (if (Looper.myLooper() == Looper.getMainLooper()) Server.current() else Server.get()) != null

    /** User-facing; null when available. */
    fun problem(): Wording? = if (available()) null else wording(R.string.service_not_running)

    /** [fallback] if the server is down or the call fails. */
    private inline fun <T> withService(fallback: T, call: (IDisplayService) -> T): T {
        val s = (if (available()) bind() else null) ?: return fallback
        return try {
            call(s)
        } catch (e: RemoteException) {
            fallback
        }
    }

    /**
     * Resumes the kept display, else creates one; [home] starts where the display doesn't have it.
     * Returns what detaches it; null without the server.
     */
    fun open(target: Surface, width: Int, height: Int, density: Int, home: String): Runnable? {
        val s = bind() ?: return null
        return try {
            var id = s.resume(target, width, height, density)
            if (id >= 0) {
                Log.i(TAG, "Display back as the last session left it")
                // A crash takes home off it.
                if (!s.hasTask(home)) {
                    Log.w(TAG, "Home was gone from it, starting it again")
                    s.launch(home)
                }
            } else {
                id = s.create(target, width, height, density)
                if (id < 0) return null
                s.launch(home)
                Log.i(TAG, "Display up")
            }
            displayId = id
            active = s
            watchSeen(s, true)
            Runnable {
                active = null
                displayId = null
                watchSeen(s, false)
                try {
                    s.detach()
                } catch (ignored: RemoteException) {
                }
            }
        } catch (e: RemoteException) {
            Log.w(TAG, "Display service failed", e)
            null
        }
    }

    /** A throwaway display; [app] is asked to exit on back. Null without the server. */
    fun openPreview(target: Surface, width: Int, height: Int, density: Int, app: String): Runnable? {
        val s = bind() ?: return null
        return try {
            val id = s.create(target, width, height, density)
            if (id < 0) return null
            s.launchExitingOnBack(app)
            displayId = id
            active = s
            watchSeen(s, true)
            Runnable {
                active = null
                displayId = null
                watchSeen(s, false)
                try {
                    s.release()
                } catch (ignored: RemoteException) {
                }
            }
        } catch (e: RemoteException) {
            Log.w(TAG, "Display service failed", e)
            null
        }
    }

    fun appEnded(): Boolean = try {
        active?.appEnded() == true
    } catch (e: RemoteException) {
        false
    }

    fun launch(component: String) {
        try {
            active?.launch(component)
        } catch (ignored: RemoteException) {
        }
    }

    /** How [pkg] last looked on the display, if it's there and allows it. Blocks. */
    fun snapshot(pkg: String): Bitmap? = try {
        active?.snapshot(pkg)?.use { Bitmap.wrapHardwareBuffer(it, null) }
    } catch (e: RemoteException) {
        null
    }

    /** As [snapshot], from the phone's recents. */
    fun phoneSnapshot(pkg: String): Bitmap? = withService(null) { s -> s.phoneSnapshot(pkg)?.use { Bitmap.wrapHardwareBuffer(it, null) } }

    /** The packages used most on the phone lately, most first. Blocks. */
    fun mostUsed(): List<String> = withService(emptyList()) { it.mostUsed().toList() }

    /** False without a display. */
    fun bringOver(component: ComponentName): Boolean {
        val s = active ?: return false
        Thread {
            try {
                s.bringOver(component.flattenToString())
            } catch (ignored: RemoteException) {
            }
        }.start()
        return true
    }

    /** Replaces [pkg] with [apk] silently and reopens it; false without the server. Blocks. */
    fun install(apk: java.io.File, pkg: String): Boolean {
        val s = bind() ?: return false
        return try {
            ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use {
                s.install(it, "$pkg/${PhoneRemoteActivity::class.java.name}")
            }
        } catch (e: RemoteException) {
            Log.w(TAG, "Couldn't install", e)
            false
        } finally {
            apk.delete()
        }
    }

    /** Blocks while the server is asked for. */
    fun launchOnPhone(component: String) {
        withService(Unit) { it.launchOnPhone(component) }
    }

    /** Without Android's prompt. Blocks. */
    fun enableBluetooth() {
        withService(Unit) { it.enableBluetooth() }
    }

    fun disconnectDevice(address: String): Boolean = withService(false) { it.disconnectDevice(address) }

    fun connectDevice(address: String): Boolean = withService(false) { it.connectDevice(address) }

    fun nameDevice(address: String, name: String?): Boolean = withService(false) { it.nameDevice(address, name) }

    fun unpairDevice(address: String): Boolean = withService(false) { it.unpairDevice(address) }

    fun interfaceMac(iface: String): String? =
        withService(null) { s -> s.interfaceMac(iface)?.takeIf { MAC.matches(it) } }

    /** Null too where the primary WiFi isn't [ssid], if given. */
    fun wifiMac(ssid: String?): String? = withService(null) { it.wifiMac(ssid) }

    /** Asks Android to switch over, which [onPrimary] says it has. False where it refuses, or without the server. */
    fun joinPrimary(details: WifiDetails): Boolean = withService(false) { it.joinPrimary(details.ssid, details.passphrase) }

    fun onPrimary(ssid: String): Boolean = withService(false) { it.onPrimary(ssid) }

    fun leavePrimary(ssid: String?) {
        withService(Unit) { it.leavePrimary(ssid) }
    }

    /** Cropped as the system would for this size. Null for live wallpapers or without the server. Blocks. */
    fun framedWallpaper(width: Int, height: Int): Bitmap? {
        val s = (if (available()) bind() else null) ?: return null
        return try {
            s.wallpaperOriginal()?.use { original ->
                val decoder = BitmapRegionDecoder.newInstance(original)
                val c = s.wallpaperCrop(width, height)
                val crop = if (c != null && c.size == 4) {
                    Rect(c[0], c[1], c[2], c[3])
                } else {
                    Rect(0, 0, decoder.width, decoder.height)
                }
                crop.intersect(0, 0, decoder.width, decoder.height)
                val options = BitmapFactory.Options().apply { inSampleSize = 1 }
                while (crop.width() / (options.inSampleSize * 2) >= width &&
                    crop.height() / (options.inSampleSize * 2) >= height
                ) {
                    options.inSampleSize *= 2
                }
                Log.i(
                    TAG,
                    "Wallpaper for ${width}x$height: $crop of ${decoder.width}x${decoder.height}",
                )
                val bitmap = decoder.decodeRegion(crop, options)
                decoder.recycle()
                bitmap
            }
        } catch (e: RemoteException) {
            Log.w(TAG, "No framed wallpaper", e)
            null
        } catch (e: IOException) {
            Log.w(TAG, "No framed wallpaper", e)
            null
        } catch (e: RuntimeException) {
            Log.w(TAG, "No framed wallpaper", e)
            null
        }
    }

    fun systemLog(part: Int): ParcelFileDescriptor? = withService(null) { it.systemLog(part) }

    /** Null from a server older than the app, which lacks it. */
    fun globalSetting(name: String): String? = withService(null) { s ->
        try {
            s.globalSetting(name)
        } catch (e: RuntimeException) {
            null
        }
    }

    fun inputBlocked(): Boolean = withService(false) { s ->
        try {
            s.inputBlocked()
        } catch (e: RuntimeException) {
            false
        }
    }

    /** The phone's audio output. Null without the server, or where it can't capture. Blocks. */
    fun captureAudio(sampleRate: Int, channels: Int): ParcelFileDescriptor? = withService(null) { s ->
        try {
            s.captureAudio(sampleRate, channels)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't capture audio", e)
            null
        }
    }

    /** Ends [captureAudio] with what's playing moved to the phone. Blocks. */
    fun releaseAudio() = withService(Unit) { s ->
        try {
            s.releaseAudio()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't release audio", e)
            Unit
        }
    }

    fun setAppOp(pkg: String, op: String, allowed: Boolean): Boolean = withService(false) { s ->
        try {
            s.setAppOp(pkg, op, allowed)
        } catch (e: RuntimeException) {
            false
        }
    }

    /** The phone's dark theme setting, by `cmd uimode night`'s name; null where unknown. Blocks. */
    fun nightMode(): String? = withService(null) { s ->
        try {
            s.nightMode()
        } catch (e: RuntimeException) {
            null
        }
    }

    /** Sets [nightMode]; false on failure. Blocks. */
    fun setNightMode(mode: String): Boolean = withService(false) { s ->
        try {
            s.setNightMode(mode)
        } catch (e: RuntimeException) {
            false
        }
    }

    /** The way Android allows; null without the server. */
    fun androidAutoBlock(): AndroidAutoBlock? = withService(null) { s ->
        try {
            AndroidAutoBlock.named(s.androidAutoBlock())
        } catch (e: RuntimeException) {
            null
        }
    }

    /** Null where the server went away, maybe having done it. */
    fun blockAndroidAuto(how: AndroidAutoBlock, holder: IBinder): Boolean? = withService(null) { s ->
        try {
            s.blockAndroidAuto(how.name, holder)
        } catch (e: RuntimeException) {
            false
        }
    }

    fun unblockAndroidAuto(how: AndroidAutoBlock): Boolean = withService(false) { s ->
        try {
            s.unblockAndroidAuto(how.name)
        } catch (e: RuntimeException) {
            false
        }
    }

    fun setSystemLog(on: Boolean, fileKb: Int) = withService(Unit) { s ->
        try {
            s.setSystemLog(on, fileKb)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't set the system log", e)
        }
    }

    fun clearSystemLog() = withService(Unit) { s ->
        try {
            s.clearSystemLog()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't clear the system log", e)
        }
    }

    /** Zero without the server. */
    fun systemLogSize(): Long = withService(0L) { s ->
        try {
            s.systemLogSize()
        } catch (e: RuntimeException) {
            0L
        }
    }

    /** False without the server. */
    fun forceStop(pkg: String): Boolean = withService(false) { s ->
        try {
            s.forceStop(pkg)
            true
        } catch (e: RuntimeException) {
            false
        }
    }

    /** Null without the server. */
    fun listening(port: Int): Boolean? = withService(null) { s ->
        try {
            s.listening(port)
        } catch (e: RuntimeException) {
            null
        }
    }

    fun bluetoothAddress(): String? = withService(null) { it.bluetoothAddress() }

    fun adapterAddress(): String? = withService(null) { it.adapterAddress() }

    /** Grants permissions without prompting. Blocks. */
    fun setUp(pkg: String, permissions: Array<String>, notificationListener: String?) {
        val s = (if (available()) bind() else null) ?: return
        try {
            s.grant(pkg, permissions)
            if (notificationListener != null) s.allowNotificationListener(notificationListener)
        } catch (e: RemoteException) {
            Log.w(TAG, "Couldn't set Slipstream up", e)
        }
    }

    private fun bind(): IDisplayService? = Server.get()

    /** Drops the display kept for the next session. */
    fun unbind() {
        active = null
        try {
            Server.current()?.release()
        } catch (ignored: RemoteException) {
        }
    }
}
