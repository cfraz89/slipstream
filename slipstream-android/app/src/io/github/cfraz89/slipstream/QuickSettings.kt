package io.github.cfraz89.slipstream

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import io.github.cfraz89.slipstream.launcher.DashScale
import io.github.cfraz89.slipstream.launcher.DashSettings
import io.github.cfraz89.slipstream.launcher.DashSound
import io.github.cfraz89.slipstream.launcher.HomeDash
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.scan

/** The dash's Settings, for the device connected and its profile. */
object QuickSettings {
    private val main = Handler(Looper.getMainLooper())
    private val applyScale = Runnable {
        val session = Session.current ?: return@Runnable
        Dash.staysOpen()
        session.layoutChanged()
    }

    fun read(context: Context, profile: String) = DashSettings(
        PhoneTheme.chosen(context, profile), scale(ScreenStream.scale(context)),
        device = Profiles.activeDeviceName(context),
        profile = (Profiles.all(context).firstOrNull { it.id == profile } ?: Profiles.default(context)).name,
        views = DashViews.chosen(context, profile),
        sound = device(context)?.let { DashSound(it.sound, it.title, it.shownIcon.res) },
    )

    private fun device(context: Context) = DevicePrefs.current(context)?.let { address ->
        Devices.all(context).firstOrNull { it.address.equals(address, ignoreCase = true) }
    }

    /** Of the session's profile, or its last. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun follow(context: Context): Flow<DashSettings> {
        val global = Profiles.global(context)
        return global.changes().map { Profiles.active(context)?.id }
            .scan(Profiles.currentId(context)) { last, active -> active ?: last }
            .distinctUntilChanged()
            .flatMapLatest { profile -> merge(global.changes(), Profiles.prefsOf(context, profile).changes()).map { read(context, profile) } }
            .distinctUntilChanged()
    }

    private fun scale(percent: Int) = DashScale(percent, DeviceScale.RANGE, DeviceScale.STEP)

    /** Has the dash work them. */
    fun connect(context: Context) {
        HomeDash.changeTheme = { PhoneTheme.choose(context, Profiles.currentId(context), it) }
        HomeDash.changeView = { section, view -> DashViews.choose(context, Profiles.currentId(context), section, view) }
        HomeDash.changeSound = { output ->
            device(context)?.let { device -> Devices.edit(context, device.address, device.name) { it.copy(sound = output) } }
        }
        HomeDash.changeScale = { change -> changeScale(context, change) }
        HomeDash.disconnect = {
            context.startService(Intent(context, SlipstreamService::class.java).setAction(SlipstreamService.ACTION_DISCONNECT))
        }
    }

    private fun changeScale(context: Context, change: (DashScale) -> Int) {
        val address = DevicePrefs.current(context) ?: return
        val now = scale(ScreenStream.scale(context, address))
        val then = change(now)
        if (then == now.percent) return
        DeviceScale.save(context, address, then)
        main.removeCallbacks(applyScale)
        main.postDelayed(applyScale, DeviceScale.LIVE_SETTLE_MS)
    }
}
