package io.github.cfraz89.slipstream

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.StringRes

/** Slipstream mode or Android Auto, per profile and switchable mid-session; plus the listening switch. */
object SlipstreamMode {
    private const val PREF = "mode"
    /** Stored value. */
    private const val SLIPSTREAM = "unlimited"
    private const val ANDROID_AUTO = "android_auto"

    /** Unset or unknown values mean Slipstream mode. */
    fun isOn(context: Context) = Profiles.prefs(context).getString(PREF, SLIPSTREAM) != ANDROID_AUTO

    fun setOn(context: Context, on: Boolean, from: String) {
        Log.i("slipstream", "Mode: ${if (on) "Slipstream" else "Android Auto"}, from $from")
        Profiles.prefs(context).edit().putString(PREF, if (on) SLIPSTREAM else ANDROID_AUTO).commit()
        AndroidAutoBlocker.refresh(context)
        SetupNews.changed()
        Session.current?.layoutChanged()
    }

    @StringRes
    fun name(context: Context) = if (isOn(context)) R.string.slipstream_mode else R.string.android_auto

    /** What a connected-device foreground service needs to start. */
    fun ready(context: Context) = SetupIssue.permissionsGranted(context)

    /** Disconnect turns it off. */
    fun isListening(context: Context) = Profiles.global(context).getBoolean("listening", true)

    fun setListening(context: Context, on: Boolean) {
        Profiles.global(context).edit().putBoolean("listening", on).apply()
        Listening.reset(context)
    }

    fun listen(context: Context) = start(context, null)

    /** Tries again after a failure, of the service or a connection. */
    fun retry(context: Context) {
        Listening.reset(context)
        start(context, SlipstreamService.ACTION_RETRY)
    }

    /** Has the service, started if need be, do [action] to the device at [address]. */
    fun tell(context: Context, action: String, address: String) {
        if (ready(context)) context.startService(SlipstreamService.intent(context, action, address))
        else Log.w("slipstream", "Not doing $action: permissions missing")
    }

    private fun start(context: Context, action: String?) {
        if (!isListening(context)) return
        // A setup issue, shown as one.
        if (!ready(context)) {
            Log.w("slipstream", "Not listening: permissions missing")
            return
        }
        try {
            context.startForegroundService(Intent(context, SlipstreamService::class.java).setAction(action))
            Listening.expectService(context)
        } catch (e: IllegalStateException) {
            refused(context, e)
        } catch (e: SecurityException) {
            refused(context, e)
        }
    }

    private fun refused(context: Context, e: Exception) =
        Listening.failed(
            context, wording(R.string.slipstream_not_started),
            wording(R.string.android_refused, e.message ?: e.javaClass.simpleName), e,
        )
}
