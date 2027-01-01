package io.github.cfraz89.slipstream

import android.content.Context
import android.os.Binder
import android.util.Log
import io.github.cfraz89.slipstream.aa.AndroidAuto
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Keeps Android Auto off Bluetooth while it's Slipstream's [Turn], as it takes a device the moment it links. */
object AndroidAutoBlocker {
    private const val TAG = "slipstream"
    /** The [AndroidAutoBlock] that may be in place, which outlives the app. */
    const val LEFT_BLOCKED = "android_auto_block"
    private const val MAY_DISABLE = "disable_android_auto"
    /** After the server fails to block or unblock it. */
    private const val RETRY_MS = 5_000L

    /** The server lifts the block once this dies. */
    private val holder = Binder()
    private val worker = Executors.newSingleThreadScheduledExecutor()
    /** By the server now connected. Only on [worker]. */
    private var held = false
    /** Only on [worker]. */
    private var retry: ScheduledFuture<*>? = null
    /** Last announced. Only on [worker]. */
    private var allowed: AndroidAutoBlock? = null

    /** The user's answer to disabling Android Auto where its Bluetooth can't be blocked; null until given. */
    fun mayDisable(context: Context): Boolean? {
        val prefs = Profiles.global(context)
        return if (prefs.contains(MAY_DISABLE)) prefs.getBoolean(MAY_DISABLE, false) else null
    }

    fun setMayDisable(context: Context, may: Boolean) {
        Profiles.global(context).edit().putBoolean(MAY_DISABLE, may).apply()
        refresh(context)
    }

    private fun enabledDevices(context: Context) =
        Devices.all(context).filter { it.enabled || Devices.isOnce(it.address) }.map { Bluetooth.takesAndroidAuto(context, it.address) }

    /** Android Auto mode needs it working. */
    private fun wanted(context: Context) = SlipstreamService.running && SlipstreamMode.isOn(context) &&
        Turn.blocks(Bluetooth.turn, enabledDevices(context))

    /** What keeps an enabled device open to Android Auto. Blocks. */
    fun issue(context: Context): SetupIssue? {
        if (!AndroidAuto.enabled(context) || !Turn.blocks(Turn.Slipstream, enabledDevices(context))) return null
        return when (Shell.androidAutoBlock()) {
            AndroidAutoBlock.REFUSED -> SetupIssue.BLOCK_REFUSED
            AndroidAutoBlock.DISABLE -> SetupIssue.BLOCK_DISABLES.takeIf { mayDisable(context) == null }
            AndroidAutoBlock.BLUETOOTH, null -> null
        }
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        worker.execute { apply(app) }
    }

    /** For the user to use Slipstream instead. Android Auto holds the device's link from before it's projecting. */
    fun takeBack(context: Context) {
        val app = context.applicationContext
        worker.execute {
            apply(app)
            stop("taking the device back")
        }
    }

    /** A new server holds nothing yet. */
    fun serverConnected(context: Context) {
        val app = context.applicationContext
        worker.execute {
            held = false
            // Listening without the service means it's starting.
            if (SlipstreamService.running || !SlipstreamMode.isListening(app)) apply(app)
        }
    }

    private fun apply(context: Context) {
        val left = AndroidAutoBlock.named(Profiles.global(context).getString(LEFT_BLOCKED, null))
        val withdrawn = left == AndroidAutoBlock.DISABLE && mayDisable(context) != true
        if (withdrawn || !wanted(context)) {
            if (left != null && unblock(context, left)) handOver(context)
        } else if (!held && AndroidAuto.installed(context)) {
            block(context, left)
        }
    }

    private fun block(context: Context, left: AndroidAutoBlock?) {
        val how = Shell.androidAutoBlock() ?: return
        if (how != allowed) {
            Log.i(TAG, "Android Auto block this phone allows: $how, left $left, enabled ${AndroidAuto.enabled(context)}")
            allowed = how
            SetupNews.changed()
        }
        if (left != null && left != how && !unblock(context, left)) return
        // Someone else disabled it, so it isn't Slipstream's to enable again.
        if (how == AndroidAutoBlock.REFUSED || (left != how && !AndroidAuto.enabled(context))) return
        // Disabling it would end a session over USB.
        if (how == AndroidAutoBlock.DISABLE && (mayDisable(context) != true || Bluetooth.projecting(context))) return
        keepLeft(context, how)
        val blocked = Shell.blockAndroidAuto(how, holder)
        held = blocked == true
        Log.i(TAG, "Blocking Android Auto by $how: ${blocked ?: "server gone"}; enabled ${AndroidAuto.enabled(context)}")
        if (blocked == false) {
            keepLeft(context, null)
            retry(context)
        }
    }

    /** A server that's gone is tried again by [serverConnected]. */
    private fun retry(context: Context) {
        retry?.cancel(false)
        retry = if (Shell.available()) worker.schedule({ apply(context) }, RETRY_MS, TimeUnit.MILLISECONDS) else null
    }

    private fun unblock(context: Context, left: AndroidAutoBlock): Boolean {
        if (!Shell.unblockAndroidAuto(left)) {
            retry(context)
            return false
        }
        held = false
        keepLeft(context, null)
        Log.i(TAG, "Unblocked Android Auto by $left; enabled ${AndroidAuto.enabled(context)}")
        return true
    }

    /** Android Auto dials a device as it links or as it starts itself. */
    private fun handOver(context: Context) {
        val turn = Bluetooth.turn
        if (turn is Turn.AndroidAuto && turn.linked && !Bluetooth.projecting(context)) stop("so it finds ${turn.address}")
    }

    private fun stop(why: String) {
        Log.i(TAG, "Restarting Android Auto, $why: ${Shell.forceStop(AndroidAuto.PACKAGE)}")
        // Killed, it can't broadcast that it stopped projecting.
        SetupNews.changed()
    }

    /** For a log bundle. Blocks. */
    fun describe(context: Context): String {
        val app = when {
            !AndroidAuto.installed(context) -> "not installed"
            AndroidAuto.enabled(context) -> "enabled"
            else -> "disabled"
        }
        val takes = Devices.all(context).joinToString {
            "${it.title} ${if (it.enabled) "enabled" else "disabled"} ${Bluetooth.takesAndroidAuto(context, it.address)}"
        }
        return "$app, ${Bluetooth.turn}, phone allows ${Shell.androidAutoBlock() ?: "unknown"}, " +
            "may disable ${mayDisable(context) ?: "unasked"}, " +
            "in place ${Profiles.global(context).getString(LEFT_BLOCKED, null) ?: "none"}; taken by: $takes"
    }

    /** Written before blocking, in case the app dies meanwhile. */
    private fun keepLeft(context: Context, how: AndroidAutoBlock?) {
        Profiles.global(context).edit().putString(LEFT_BLOCKED, how?.name).commit()
    }
}
