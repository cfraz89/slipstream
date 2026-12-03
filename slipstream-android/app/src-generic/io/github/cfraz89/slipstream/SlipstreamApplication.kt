package io.github.cfraz89.slipstream

import android.app.Application
import io.github.cfraz89.slipstream.launcher.AppRepository
import io.github.cfraz89.slipstream.launcher.LauncherPreview
import io.github.cfraz89.slipstream.launcher.Prefs
import io.github.cfraz89.slipstream.launcher.Wallpapers

/** Wires the launcher to what only the app can reach: Shizuku and profile settings. */
class SlipstreamApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Reports.apply(this)
        Wallpapers.phoneFramed = ShizukuDisplay::framedWallpaper
        AppRepository.bringOver = ShizukuDisplay::bringOver
        // The launcher isn't a ProfileEditor, so a preview passes its profile explicitly.
        Prefs.profile = { context -> LauncherPreview.profile?.let { Profiles.prefsOf(context, it) } ?: Profiles.prefs(context) }
    }
}
