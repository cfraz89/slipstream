package io.github.cfraz89.slipstream

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import io.github.cfraz89.slipstream.launcher.DashScale
import io.github.cfraz89.slipstream.launcher.DashSettings
import io.github.cfraz89.slipstream.launcher.HomeDash
import kotlin.concurrent.thread

/** The dash's Settings, for the device connected. */
object QuickSettings {
    private val main = Handler(Looper.getMainLooper())
    private val applyScale = Runnable {
        val session = Session.current ?: return@Runnable
        Dash.staysOpen()
        session.layoutChanged()
    }

    fun read(context: Context): DashSettings {
        val scale = ScreenStream.scale(context)
        return DashSettings(
            PhoneTheme.chosen(context),
            DashScale(scaleMultiplier(scale), scale > DeviceScale.RANGE.first, scale < DeviceScale.RANGE.last),
        )
    }

    /** Has the dash work them. */
    fun connect(context: Context) {
        HomeDash.changeTheme = { theme ->
            PhoneTheme.choose(context, theme)
            thread(name = "slipstream-theme") { PhoneTheme.show(context, theme) }
        }
        HomeDash.stepScale = { by -> stepScale(context, by) }
        HomeDash.disconnect = {
            context.startService(Intent(context, SlipstreamService::class.java).setAction(SlipstreamService.ACTION_DISCONNECT))
        }
    }

    private fun stepScale(context: Context, by: Int) {
        val address = DevicePrefs.current(context) ?: return
        DeviceScale.save(context, address, steppedScale(ScreenStream.scale(context, address), by, DeviceScale.RANGE, DeviceScale.STEP))
        main.removeCallbacks(applyScale)
        main.postDelayed(applyScale, DeviceScale.LIVE_SETTLE_MS)
    }
}
