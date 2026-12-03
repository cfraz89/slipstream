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

class SetupStep(val issue: SetupIssue, val action: String, val help: Help, val onClick: () -> Unit)

object SetupActions {
    const val REQUEST_PERMISSIONS = 1
    const val REQUEST_SHIZUKU = 4

    /** For the weather and the bar's network type; not setup issues. */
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
        // App exclusion is in the VPN app; Android's VPN page only has on/off.
        SetupIssue.TAILSCALE -> SetupStep(issue, "Tailscale", SetupHelp.tailscale) {
            activity.packageManager.getLaunchIntentForPackage(SetupIssue.TAILSCALE_PACKAGE)?.let(activity::startActivity)
        }
        SetupIssue.VPN -> SetupStep(issue, "VPN", SetupHelp.vpn) {
            activity.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        }
    }

    fun installShizuku(context: Context) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/rushiranpise/Shizuku-Next/releases/latest")),
        )
    }

    /**
     * Grants permissions and turns Bluetooth on through Shizuku, then calls [done] on the main
     * thread. Optional permissions are tried once per process so a refusal can't loop.
     */
    fun autoSetUp(activity: Activity, done: () -> Unit) {
        val grant = !SetupIssue.permissionsGranted(activity)
        // Now playing needs a notification listener to see media sessions.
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
