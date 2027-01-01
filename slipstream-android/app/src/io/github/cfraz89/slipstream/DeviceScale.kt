package io.github.cfraz89.slipstream

import android.content.Context
import android.os.Handler
import android.os.Looper

/** A device's scale, in percent. */
object DeviceScale {
    val RANGE = 25..300
    const val STEP = 25
    /** Applied live, each step reconnects Android Auto or reflows every app on the display. */
    const val LIVE_SETTLE_MS = 1_500L

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val apply = Runnable { Session.current?.layoutChanged() }

    /** Saves it, and has a session with [address] show it once it's settled. */
    fun change(context: Context, address: String, scale: Int) {
        save(context, address, scale)
        if (!address.equals(Profiles.activeDeviceAddress(), ignoreCase = true)) return
        main.removeCallbacks(apply)
        main.postDelayed(apply, LIVE_SETTLE_MS)
    }

    fun save(context: Context, address: String, scale: Int) {
        DevicePrefs.put(context, address, ScreenStream.KEY_SCALE, scale.toString())
        DevicePrefs.put(context, address, ScreenStream.KEY_DENSITY, null)
        DisplayStills.forget(context, (Profiles.profileOf(context, address) ?: Profiles.default(context)).id)
    }
}
