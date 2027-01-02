package io.github.cfraz89.slipstream

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.annotation.StringRes
import io.github.cfraz89.slipstream.aa.AndroidAuto

/** Asked before [SetupStep.onClick], which it replaces. */
class Ask(
    @StringRes val title: Int, val text: Wording,
    @StringRes val yes: Int, val onYes: () -> Unit,
    @StringRes val no: Int, val onNo: () -> Unit,
)

class SetupStep(
    val issue: SetupIssue,
    @StringRes val action: Int,
    val help: Help,
    val ask: Ask? = null,
    val busy: Boolean = false,
    val onClick: () -> Unit,
)

object SetupActions {
    const val REQUEST_PERMISSIONS = 1

    /** For the weather and the bar's network type; not setup issues. */
    private val OPTIONAL_PERMISSIONS = arrayOf(
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.READ_PHONE_STATE,
    )

    @Volatile internal var settingUp = false
    @Volatile private var optionalTried = false
    @Volatile var grantTried = false
        private set
    @Volatile private var bluetoothTappedAt = 0L
    private const val BLUETOOTH_MS = 10_000L

    fun steps(activity: Activity): Loadable<List<SetupStep>> = SetupIssue.of(activity).map { issues -> issues.map { step(activity, it) } }

    internal fun step(activity: Activity, issue: SetupIssue): SetupStep = when (issue) {
        SetupIssue.DEVELOPER_OPTIONS -> SetupStep(issue, R.string.open,SetupHelp.developerOptions) {
            open(activity, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
        }
        SetupIssue.WIRELESS_DEBUGGING -> SetupStep(issue, R.string.open,SetupHelp.wirelessDebugging) {
            Pairing.openWirelessDebugging(activity)
        }
        SetupIssue.NOT_PAIRED -> SetupStep(
            issue, R.string.step_pair,SetupHelp.pair,
            if (PairingReader.on(activity) || PairingReader.canEnable(activity)) null else readCode(activity),
            busy = Pairing.busy,
        ) {
            PairingReader.enable(activity)
            Pairing.begin(activity)
        }
        SetupIssue.SERVER_STOPPED -> SetupStep(issue, R.string.step_start, SetupHelp.serverStopped(ServerStarter.lastError)) {
            ServerStarter.requestStart(activity)
        }
        SetupIssue.ANDROID_AUTO_MISSING -> SetupStep(issue, R.string.install,SetupHelp.installAndroidAuto) {
            installAndroidAuto(activity)
        }
        SetupIssue.ANDROID_AUTO_SERVER -> SetupStep(issue, R.string.open,SetupHelp.headUnitServer) {
            open(activity, AndroidAuto.settings())
        }
        SetupIssue.PERMISSIONS -> SetupStep(issue, R.string.step_allow,SetupHelp.permissions) {
            activity.requestPermissions(SettingsActivity.PERMISSIONS, REQUEST_PERMISSIONS)
        }
        SetupIssue.USB_DEBUGGING -> SetupStep(issue, R.string.step_turn_on,SetupHelp.usbDebugging) {
            if (!ServerStarter.keepAdb(activity)) {
                open(activity, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            }
        }
        SetupIssue.SETTINGS_REFUSED -> SetupStep(issue, R.string.open,SetupHelp.settingsRefused) {
            open(activity, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }
        SetupIssue.INPUT_BLOCKED -> SetupStep(issue, R.string.open,SetupHelp.inputBlocked) {
            open(activity, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }
        SetupIssue.BLOCK_REFUSED -> SetupStep(issue, R.string.open,SetupHelp.blockRefused) {
            open(activity, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
        }
        SetupIssue.BLOCK_DISABLES -> SetupStep(issue, R.string.step_choose,SetupHelp.blockDisables, mayDisable(activity)) {}
        SetupIssue.BLUETOOTH_OFF -> SetupStep(
            issue, R.string.step_turn_on,SetupHelp.bluetooth,
            busy = System.currentTimeMillis() - bluetoothTappedAt < BLUETOOTH_MS,
        ) {
            if (Shell.available()) {
                // Until the list rechecks, which drops the issue once it's on.
                bluetoothTappedAt = System.currentTimeMillis()
                Thread({ Shell.enableBluetooth() }, "slipstream-bluetooth").start()
            } else if (!granted(activity, arrayOf(Manifest.permission.BLUETOOTH_CONNECT))) {
                // The enable prompt needs it.
                activity.requestPermissions(SettingsActivity.PERMISSIONS, REQUEST_PERMISSIONS)
            } else {
                activity.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
        }
        // App exclusion is in the VPN app; Android's VPN page only has on/off.
        SetupIssue.TAILSCALE -> SetupStep(issue, R.string.tailscale,SetupHelp.tailscale) {
            activity.packageManager.getLaunchIntentForPackage(SetupIssue.TAILSCALE_PACKAGE)?.let(activity::startActivity)
        }
        SetupIssue.VPN -> SetupStep(issue, R.string.vpn,SetupHelp.vpn) {
            open(activity, Intent(Settings.ACTION_VPN_SETTINGS))
        }
    }

    fun installAndroidAuto(context: Context) = open(
        context,
        Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${AndroidAuto.PACKAGE}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )

    /** Some skins drop the specific settings pages, Android Auto has none while disabled, and a phone may have no Play Store. */
    fun open(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(intent.flags))
        }
    }

    private fun mayDisable(activity: Activity) = Ask(
        R.string.disable_aa_ask, wording(R.string.disable_aa_detail),
        R.string.disable, { AndroidAutoBlocker.setMayDisable(activity, true) },
        R.string.leave_on, { AndroidAutoBlocker.setMayDisable(activity, false) },
    )

    private fun readCode(activity: Activity) = Ask(
        R.string.pair_automatically, wording(R.string.pair_automatically_detail),
        R.string.enable, {
            Pairing.awaitReader()
            PairingReader.open(activity)
        },
        R.string.pair_manually, { Pairing.begin(activity) },
    )

    /**
     * Grants permissions through the shell server, then calls [done] on the main
     * thread. Optional permissions are tried once per process so a refusal can't loop.
     */
    fun autoSetUp(activity: Activity, done: () -> Unit) {
        val grant = !SetupIssue.permissionsGranted(activity)
        // Now playing needs a notification listener to see media sessions.
        val media = ComponentName(activity, "io.github.cfraz89.slipstream.launcher.MediaListener")
        val listener = !activity.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(media)
        val optional = !optionalTried && (!granted(activity, OPTIONAL_PERMISSIONS) || listener)
        if (settingUp || !(grant || optional) || !Shell.available()) return
        settingUp = true
        optionalTried = true
        Thread({
            Shell.setUp(
                activity.packageName, SettingsActivity.PERMISSIONS + OPTIONAL_PERMISSIONS,
                if (listener) media.flattenToString() else null,
            )
            if (grant) {
                grantTried = true
                SetupNews.changed()
            }
            activity.runOnUiThread {
                settingUp = false
                done()
            }
        }, "slipstream-setup").start()
    }

    private fun granted(context: Context, permissions: Array<String>) =
        permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
}
