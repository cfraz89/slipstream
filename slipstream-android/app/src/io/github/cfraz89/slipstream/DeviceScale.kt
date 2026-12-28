package io.github.cfraz89.slipstream

import android.content.Context

/** A device's scale, in percent. */
object DeviceScale {
    val RANGE = 25..300
    const val STEP = 25
    /** Applied live, each step reconnects Android Auto or reflows every app on the display. */
    const val LIVE_SETTLE_MS = 1_500L

    /** The session shows it from [Session.layoutChanged]. */
    fun save(context: Context, address: String, scale: Int) {
        DevicePrefs.put(context, address, ScreenStream.KEY_SCALE, scale.toString())
        DevicePrefs.put(context, address, ScreenStream.KEY_DENSITY, null)
        DisplayStills.forget(context, (Profiles.profileOf(context, address) ?: Profiles.default(context)).id)
    }
}
