package io.github.cfraz89.slipstream

import android.content.Context
import android.content.Intent
import io.github.cfraz89.slipstream.launcher.DashScale
import io.github.cfraz89.slipstream.launcher.DashScales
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
    fun read(context: Context, profile: String) = DashSettings(
        PhoneTheme.chosen(context, profile), scales(context),
        device(context)?.takeIf { it.takesSound != false }?.let { DashSound(it.sound, it.title, it.shownIcon.res) },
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

    private fun scales(context: Context) = DashScales(
        ScreenStream.scale(context), DevicePrefs.current(context)?.let { AppOverrides.scales(context, it) }.orEmpty(),
        DeviceScale.RANGE, DeviceScale.STEP,
    )

    /** Has the dash work them. */
    fun connect(context: Context) {
        HomeDash.changeTheme = { PhoneTheme.choose(context, Profiles.currentId(context), it) }
        HomeDash.changeSound = { output ->
            device(context)?.let { device -> Devices.edit(context, device.address, device.name) { it.picking(output) } }
        }
        HomeDash.changeScale = { change -> Dash.front?.let { changeScale(context, it, change) } }
        HomeDash.disconnect = {
            context.startService(Intent(context, SlipstreamService::class.java).setAction(SlipstreamService.ACTION_DISCONNECT))
        }
    }

    private fun changeScale(context: Context, app: String, change: (DashScale) -> Int) {
        val address = DevicePrefs.current(context) ?: return
        val now = scales(context).of(app)
        val then = change(now)
        if (then != now.percent) AppOverrides.edit(context, address, app) { it.copy(scale = then.takeIf { to -> to != now.default }) }
    }
}
