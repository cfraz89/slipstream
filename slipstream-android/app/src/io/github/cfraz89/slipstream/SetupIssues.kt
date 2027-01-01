package io.github.cfraz89.slipstream

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings
import android.os.Build
import androidx.annotation.StringRes
import io.github.cfraz89.slipstream.aa.AndroidAuto

/** Problems that prevent a session, or where it doesn't [block], are only warned about. [SetupWatch] hears of an [announced] one's fix. */
enum class SetupIssue(@StringRes val text: Int, val blocks: Boolean = true, private val announced: Boolean = true) {
    DEVELOPER_OPTIONS(R.string.issue_developer_options, announced = false),
    WIRELESS_DEBUGGING(R.string.issue_wireless_debugging, announced = false),
    NOT_PAIRED(R.string.issue_not_paired, announced = false),
    SERVER_STOPPED(R.string.issue_server_stopped, announced = false),
    USB_DEBUGGING(R.string.issue_usb_debugging),
    SETTINGS_REFUSED(R.string.issue_settings_refused, blocks = false, announced = false),
    INPUT_BLOCKED(R.string.issue_input_blocked, blocks = false, announced = false),
    BLOCK_REFUSED(R.string.issue_block_refused, blocks = false, announced = false),
    BLOCK_DISABLES(R.string.issue_block_disables, blocks = false),
    ANDROID_AUTO_MISSING(R.string.issue_android_auto_missing),
    ANDROID_AUTO_SERVER(R.string.issue_android_auto_server, announced = false),
    PERMISSIONS(R.string.issue_permissions, announced = false),
    BLUETOOTH_OFF(R.string.issue_bluetooth_off),
    TAILSCALE(R.string.issue_tailscale),
    VPN(R.string.issue_vpn),
    ;

    companion object {
        const val TAILSCALE_PACKAGE = "com.tailscale.ipn"

        /** What [Home.state] says needs setting up. */
        fun blocking(issues: List<SetupIssue>): List<Wording> = issues.filter { it.blocks }.map { wording(it.text) }

        /** Whether to look again unprompted. */
        fun recheck(found: Loadable<List<SetupIssue>>): Boolean = found.getOrNull()?.any { !it.announced } ?: true

        /** Blocks briefly; loading until wireless debugging is known, where that decides an issue. */
        fun of(context: Context): Loadable<List<SetupIssue>> {
            val served = Shell.available()
            val server = if (served) {
                Loadable.Loaded(USB_DEBUGGING.takeIf { ServerStarter.usbDebuggingOff(context) == true })
            } else {
                // The server starts through wireless debugging, in Developer options.
                val paired = ServerStarter.paired(context)
                // Debugging that's off isn't an issue where Slipstream can turn it on.
                val ready = if (ServerStarter.canWriteSettings(context)) Loadable.Loaded(true) else ServerStarter.wirelessDebuggingSeen(context)
                ServerStarter.ensure(context)
                ready.map { on ->
                    when {
                        paired && on -> SERVER_STOPPED
                        paired -> WIRELESS_DEBUGGING
                        on -> NOT_PAIRED
                        developerOptionsOff(context) -> DEVELOPER_OPTIONS
                        else -> WIRELESS_DEBUGGING
                    }
                }
            }
            return server.map { listOfNotNull(it) + others(context, served) }
        }

        private fun others(context: Context, served: Boolean): List<SetupIssue> {
            val issues = mutableListOf<SetupIssue>()
            val pm = context.packageManager
            if (served && ServerStarter.settingsRefused(context)) issues += SETTINGS_REFUSED
            if (SlipstreamMode.isOn(context)) {
                if (served && Shell.inputBlocked()) issues += INPUT_BLOCKED
                // What a device takes can't be read with Bluetooth off.
                if (served && bluetoothOn(context)) AndroidAutoBlocker.issue(context)?.let { issues += it }
            } else {
                if (!AndroidAuto.installed(context)) {
                    issues += ANDROID_AUTO_MISSING
                } else if (AndroidAuto.serverFound(context) == false) {
                    issues += ANDROID_AUTO_SERVER
                }
            }
            // The server grants these, where Android lets it.
            if ((!served || SetupActions.grantTried) && !permissionsGranted(context)) issues += PERMISSIONS
            if (!bluetoothOn(context)) issues += BLUETOOTH_OFF
            // Inside a VPN the app can't reach the device's WiFi.
            if (inVpn(context)) {
                issues += if (pm.getLaunchIntentForPackage(TAILSCALE_PACKAGE) != null) TAILSCALE else VPN
            }
            return issues
        }

        fun permissionsGranted(context: Context): Boolean {
            val media = if (Build.VERSION.SDK_INT >= 34) {
                SettingsActivity.PERMISSIONS.filter {
                    it == android.Manifest.permission.READ_MEDIA_IMAGES ||
                        it == android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                }.any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
            } else {
                context.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) ==
                    PackageManager.PERMISSION_GRANTED
            }
            return media && SettingsActivity.PERMISSIONS.filterNot {
                it == android.Manifest.permission.READ_MEDIA_IMAGES ||
                    it == android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            }.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        }

        fun bluetoothOn(context: Context): Boolean =
            context.getSystemService(BluetoothManager::class.java).adapter?.isEnabled == true

        /** Android 17 hides the setting from apps, reading 0. */
        private fun developerOptionsOff(context: Context) = Build.VERSION.SDK_INT < 37 &&
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 0

        private fun inVpn(context: Context): Boolean {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            return caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }
}
