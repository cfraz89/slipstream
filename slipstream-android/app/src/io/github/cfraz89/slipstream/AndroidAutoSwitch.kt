package io.github.cfraz89.slipstream

import android.content.Context
import android.os.SystemClock
import io.github.cfraz89.slipstream.aa.AndroidAuto
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Cuts Android Auto off Bluetooth during a CarPlay connection to a device that [Devices.suppressesAndroidAuto]:
 * its wireless channel to a device that offers both holds the device off iAP.
 */
object AndroidAutoSwitch {
    private const val OP = "BLUETOOTH_CONNECT"
    /** Elapsed realtime, which survives the app restarting. */
    private const val BUSY_AT = "android_auto_busy_at"
    private const val BUSY_DEVICE = "android_auto_busy_unit"
    /** Held past the link dropping, which a reset or retry does briefly. */
    private const val LINGER_MS = 60_000L

    private val worker = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var applied: Boolean? = null
    @Volatile private var busyDevice: String? = null
    @Volatile private var busyAt = 0L
    /** The last [busyDevice], held through the linger. */
    @Volatile private var lastDevice: String? = null
    @Volatile private var release: ScheduledFuture<*>? = null

    fun refresh(context: Context) = update(context, busyDevice)

    /** [device]: connecting to or connected to it over CarPlay; null when neither. */
    fun update(context: Context, device: String?) {
        val now = SystemClock.elapsedRealtime()
        val prefs = Profiles.global(context)
        // Kept, so a restarted app still holds Android Auto off while the device reconnects.
        if (busyAt == 0L) {
            busyAt = prefs.getLong(BUSY_AT, 0L).takeIf { it <= now } ?: 0L
            lastDevice = prefs.getString(BUSY_DEVICE, null)
        }
        if (device != null) {
            busyAt = now
            lastDevice = device
            prefs.edit().putLong(BUSY_AT, now).putString(BUSY_DEVICE, device).apply()
        }
        busyDevice = device
        val busy = device != null
        if (!AndroidAuto.installed(context)) return
        val lingering = !busy && busyAt != 0L && now - busyAt < LINGER_MS
        if (lingering && release?.isDone != false) {
            val app = context.applicationContext
            release = worker.schedule({ refresh(app) }, LINGER_MS - (now - busyAt), TimeUnit.MILLISECONDS)
        }
        val on = !SlipstreamMode.isOn(context) || !(busy || lingering) || !Devices.suppressesAndroidAuto(context, lastDevice)
        if (on == applied) return
        applied = on
        worker.execute {
            if (!Shell.setAppOp(AndroidAuto.PACKAGE, OP, on)) applied = null
        }
    }
}
