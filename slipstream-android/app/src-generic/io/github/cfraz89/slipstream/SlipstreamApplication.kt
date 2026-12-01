package io.github.cfraz89.slipstream

import android.app.Application
import io.github.cfraz89.slipstream.launcher.AppRepository
import io.github.cfraz89.slipstream.launcher.LauncherPreview
import io.github.cfraz89.slipstream.launcher.Prefs
import io.github.cfraz89.slipstream.launcher.Wallpapers

/**
 * Starts crash reports, and hands the launcher what only the app can reach: through Shizuku, the
 * phone's wallpaper and its apps brought over; and the settings of the profile in use.
 */
class SlipstreamApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Reports.apply(this)
        Wallpapers.phoneFramed = ShizukuDisplay::framedWallpaper
        AppRepository.bringOver = ShizukuDisplay::bringOver
        // The launcher isn't a profile's screen: previewed, it's told which profile it shows.
        Prefs.profile = { context -> LauncherPreview.profile?.let { Profiles.prefsOf(context, it) } ?: Profiles.prefs(context) }
    }
}
