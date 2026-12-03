package io.github.cfraz89.slipstream

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.util.Log
import android.view.Surface
import rikka.shizuku.Shizuku
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Client for [DisplayService], bound through Shizuku. */
object ShizukuDisplay {
    private const val TAG = "slipstream"
    private const val BIND_TIMEOUT_S = 10L
    private val MAC = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")

    private val ARGS = Shizuku.UserServiceArgs(
        ComponentName(Variant.APP_ID, DisplayService::class.java.name),
    )
        .daemon(false)
        .processNameSuffix("display")
        .debuggable(false)
        .version(46)

    @Volatile private var service: IDisplayService? = null
    private var bound = CountDownLatch(1)
    /** Set while a display is up. */
    @Volatile var active: IDisplayService? = null

    private val CONNECTION = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = IDisplayService.Stub.asInterface(binder)
            bound.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            service = null
            active = null
            bound = CountDownLatch(1)
        }
    }

    fun available(): Boolean = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: RuntimeException) {
        false
    }

    /** User-facing; null when available. */
    fun problem(): String? = try {
        when {
            !Shizuku.pingBinder() -> "Shizuku isn't running"
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                "Shizuku hasn't let Slipstream in"
            else -> null
        }
    } catch (e: RuntimeException) {
        "Shizuku isn't running"
    }

    /** [fallback] if Shizuku is down or the call fails. */
    private inline fun <T> withService(fallback: T, call: (IDisplayService) -> T): T {
        val s = (if (available()) bind() else null) ?: return fallback
        return try {
            call(s)
        } catch (e: RemoteException) {
            fallback
        }
    }

    /**
     * Resumes the kept display, else creates one showing the phone's current app or [app], over
     * [home] so backing out lands there. Returns what detaches it; null without Shizuku.
     */
    fun open(target: Surface, width: Int, height: Int, density: Int, app: String, home: String): Runnable? {
        val s = bind() ?: return null
        return try {
            if (s.resume(target, width, height, density) >= 0) {
                Log.i(TAG, "Display back as the last session left it")
            } else {
                if (s.create(target, width, height, density) < 0) return null
                s.launch(home)
                if (!s.bringFromPhone(Variant.APP_ID) && app != home) s.launch(app)
                Log.i(TAG, "Display up")
            }
            active = s
            Runnable {
                active = null
                try {
                    s.detach()
                } catch (ignored: RemoteException) {
                }
            }
        } catch (e: RemoteException) {
            Log.w(TAG, "Shizuku display service failed", e)
            null
        }
    }

    /** A throwaway display; [app] is asked to exit on back. Null without Shizuku. */
    fun openPreview(target: Surface, width: Int, height: Int, density: Int, app: String): Runnable? {
        val s = bind() ?: return null
        return try {
            if (s.create(target, width, height, density) < 0) return null
            s.launchExitingOnBack(app)
            active = s
            Runnable {
                active = null
                try {
                    s.release()
                } catch (ignored: RemoteException) {
                }
            }
        } catch (e: RemoteException) {
            Log.w(TAG, "Shizuku display service failed", e)
            null
        }
    }

    fun topPackage(): String? = try {
        active?.topPackage()
    } catch (e: RemoteException) {
        null
    }


    fun launch(component: String) {
        try {
            active?.launch(component)
        } catch (ignored: RemoteException) {
        }
    }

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

    /** Blocks while Shizuku starts the service. */
    fun launchOnPhone(component: String) {
        withService(Unit) { it.launchOnPhone(component) }
    }

    fun cycleBluetooth(): Boolean = withService(false) {
        it.cycleBluetooth()
        true
    }

    fun interfaceMac(iface: String): String? =
        withService(null) { s -> s.interfaceMac(iface)?.takeIf { MAC.matches(it) } }

    /** Blocks up to ~20 s. */
    fun joinPrimary(ssid: String, passphrase: String?): Boolean =
        withService(false) { it.joinPrimary(ssid, passphrase) }

    fun leavePrimary(ssid: String?) {
        withService(Unit) { it.leavePrimary(ssid) }
    }

    /** Cropped as the system would for this size. Null for live wallpapers or without Shizuku. Blocks. */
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

    fun bluetoothAddress(): String? =
        withService(null) { s -> s.bluetoothAddress()?.takeIf { MAC.matches(it) } }

    /** Grants permissions and turns Bluetooth on without prompting. Blocks. */
    fun setUp(
        pkg: String, permissions: Array<String>, enableBluetooth: Boolean,
        notificationListener: String?,
    ) {
        val s = (if (available()) bind() else null) ?: return
        try {
            s.grant(pkg, permissions)
            if (enableBluetooth) s.enableBluetooth()
            if (notificationListener != null) s.allowNotificationListener(notificationListener)
        } catch (e: RemoteException) {
            Log.w(TAG, "Shizuku couldn't set Slipstream up", e)
        }
    }

    private fun bind(): IDisplayService? {
        if (service == null) {
            try {
                Shizuku.bindUserService(ARGS, CONNECTION)
                bound.await(BIND_TIMEOUT_S, TimeUnit.SECONDS)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not start the Shizuku display service", e)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        return service
    }

    fun unbind() {
        active = null
        try {
            Shizuku.unbindUserService(ARGS, CONNECTION, true)
        } catch (ignored: RuntimeException) {
        }
        service = null
        bound = CountDownLatch(1)
    }
}
