package io.github.cfraz89.slipstream

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import io.github.cfraz89.slipstream.aa.AndroidAuto
import rikka.shizuku.Shizuku

/** A setup issue, the button that fixes it, and how to fix it by hand. */
class SetupStep(val issue: SetupIssue, val action: String, val help: Help, val onClick: () -> Unit)

/** What fixes each [SetupIssue], from whichever screen lists them. */
object SetupActions {
    const val REQUEST_PERMISSIONS = 1
    const val REQUEST_SHIZUKU = 4

    /** Granted with the rest, but nothing waits on them: the weather, and the bar's network type. */
    private val OPTIONAL_PERMISSIONS = arrayOf(
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.READ_PHONE_STATE,
    )

    @Volatile private var settingUp = false
    @Volatile private var optionalTried = false

    fun steps(activity: Activity): List<SetupStep> = SetupIssue.of(activity).map { step(activity, it) }

    private fun step(activity: Activity, issue: SetupIssue): SetupStep = when (issue) {
        SetupIssue.SHIZUKU_MISSING -> SetupStep(issue, "Install", SetupHelp.installShizuku) {
            installShizuku(activity)
        }
        SetupIssue.SHIZUKU_STOPPED -> SetupStep(issue, "Open", SetupHelp.shizukuStopped) {
            activity.packageManager.getLaunchIntentForPackage(SetupIssue.SHIZUKU_PACKAGE)?.let(activity::startActivity)
        }
        SetupIssue.SHIZUKU_DENIED -> SetupStep(issue, "Allow", SetupHelp.allowShizuku) {
            Shizuku.requestPermission(REQUEST_SHIZUKU)
        }
        SetupIssue.ANDROID_AUTO_MISSING -> SetupStep(issue, "Install", SetupHelp.installAndroidAuto) {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${AndroidAuto.PACKAGE}")))
        }
        SetupIssue.ANDROID_AUTO_SERVER -> SetupStep(issue, "Open", SetupHelp.headUnitServer) {
            activity.startActivity(AndroidAuto.settings())
        }
        SetupIssue.PERMISSIONS -> SetupStep(issue, "Allow", SetupHelp.permissions) {
            activity.requestPermissions(SettingsActivity.PERMISSIONS, REQUEST_PERMISSIONS)
        }
        SetupIssue.BLUETOOTH_OFF -> SetupStep(issue, "Turn on", SetupHelp.bluetooth) {
            activity.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
        // Excluding an app is the VPN app's own setting; Android's VPN page only has on/off.
        SetupIssue.TAILSCALE -> SetupStep(issue, "Tailscale", SetupHelp.tailscale) {
            activity.packageManager.getLaunchIntentForPackage(SetupIssue.TAILSCALE_PACKAGE)?.let(activity::startActivity)
        }
        SetupIssue.VPN -> SetupStep(issue, "VPN", SetupHelp.vpn) {
            activity.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        }
    }

    /** Shizuku-Next's latest release: Shizuku's package and API, still maintained. */
    fun installShizuku(context: Context) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/rushiranpise/Shizuku-Next/releases/latest")),
        )
    }

    /**
     * With Shizuku: grants what's missing and turns Bluetooth on, then calls [done] on the main
     * thread. Optional permissions are tried once per process, so a refusal can't loop.
     */
    fun autoSetUp(activity: Activity, done: () -> Unit) {
        val grant = !SetupIssue.permissionsGranted(activity)
        // The launcher's now-playing panel needs a notification listener to see media sessions.
        val media = ComponentName(activity, "io.github.cfraz89.slipstream.launcher.MediaListener")
        val listener = !activity.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(media)
        val optional = !optionalTried && (!granted(activity, OPTIONAL_PERMISSIONS) || listener)
        val bluetooth = !SetupIssue.bluetoothOn(activity)
        if (settingUp || !(grant || optional || bluetooth) || !ShizukuDisplay.available()) return
        settingUp = true
        optionalTried = true
        Thread({
            ShizukuDisplay.setUp(
                activity.packageName, SettingsActivity.PERMISSIONS + OPTIONAL_PERMISSIONS, bluetooth,
                if (listener) media.flattenToString() else null,
            )
            activity.runOnUiThread {
                settingUp = false
                done()
            }
        }, "slipstream-setup").start()
    }

    private fun granted(context: Context, permissions: Array<String>) =
        permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
}
