package io.github.cfraz89.slipstream

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.CopyOnWriteArraySet

/** A failure as the user sees it. */
class UserError(val title: Wording, override val reason: Wording, cause: Throwable? = null, message: String? = null) :
    Exception(message, cause), Worded {
    /** With a message, for logs and reports. */
    fun described(context: Context): UserError {
        val english = context.inEnglish()
        val described = UserError(title, reason, cause, "${title.text(english)}: ${reason.text(english)}")
        described.stackTrace = stackTrace
        return described
    }
}

/** Whether devices can reach Slipstream. Loading while it starts, is off or paused, or Bluetooth is off. */
object Listening {
    private const val TAG = "slipstream"
    private const val CHANNEL = "errors"
    private const val NOTIFICATION_ID = 6
    private const val START_MS = 10_000L
    /** Registering can fail briefly as Bluetooth comes up. */
    const val PATIENCE_MS = 10_000L

    var current by shared { mutableStateOf<Loadable<Unit>>(Loadable.Loading) }
        private set
    /** Called on any thread. */
    val listeners = CopyOnWriteArraySet<() -> Unit>()

    private val main = Handler(Looper.getMainLooper())
    private var check: Runnable? = null

    /** Every listener's state as one: any failure, then any still starting. */
    fun of(states: Collection<Loadable<Unit>>): Loadable<Unit> =
        states.firstOrNull { it is Loadable.Failed }
            ?: states.firstOrNull { it is Loadable.Loading }
            ?: Loadable.Loaded(Unit)

    /** A listener that has been failing for [failingMs], or null where it's meant to be down. */
    fun down(failingMs: Long?, error: Exception): Loadable<Unit> =
        if (failingMs == null || failingMs < PATIENCE_MS) {
            Loadable.Loading
        } else {
            val reason = wording(R.string.bluetooth_refused, error.message ?: error.javaClass.simpleName)
            Loadable.Failed(UserError(wording(R.string.cant_accept), reason, error))
        }

    fun set(context: Context, next: Loadable<Unit>, tags: Map<String, String> = emptyMap()) {
        synchronized(this) {
            val last = current
            // Each retry of the same failure is a new exception.
            if (last == next || (last is Loadable.Failed && next is Loadable.Failed)) return
            current = next
            val manager = context.getSystemService(NotificationManager::class.java)
            if (next is Loadable.Failed) {
                val error = (next.error as? UserError)?.described(context) ?: next.error
                Log.e(TAG, "Not listening", error)
                Reports.error(error, tags)
                alert(context, manager, next.error)
            } else {
                manager.cancel(NOTIFICATION_ID)
            }
        }
        listeners.forEach { it() }
    }

    fun failed(context: Context, title: Wording, reason: Wording, cause: Throwable? = null) =
        set(context, Loadable.Failed(UserError(title, reason, cause)))

    /** Drops a failure, for another try. */
    fun reset(context: Context) {
        synchronized(this) {
            check?.let(main::removeCallbacks)
            check = null
        }
        if (current is Loadable.Failed) set(context, Loadable.Loading)
    }

    /** Fails unless the service is up within [START_MS] of the first try. */
    fun expectService(context: Context) {
        val app = context.applicationContext
        synchronized(this) {
            if (check != null) return
            check = Runnable {
                synchronized(this) { check = null }
                if (current is Loadable.Loading && !SlipstreamService.running && SlipstreamMode.isListening(app) && SlipstreamMode.ready(app)) {
                    failed(app, wording(R.string.slipstream_not_started), wording(R.string.android_too_slow))
                }
            }.also { main.postDelayed(it, START_MS) }
        }
    }

    /** Alerts, as the service's notification is silent, or gone. */
    private fun alert(context: Context, manager: NotificationManager, error: Throwable) {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_errors), NotificationManager.IMPORTANCE_HIGH),
        )
        // Its request code sets it apart from the service's, which keeps settings open.
        val open = PendingIntent.getActivity(
            context, 1, PhoneRemoteActivity.openIntent(context).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val blocked = error.cause is ForegroundServiceStartNotAllowedException
        val reason = if (blocked) wording(R.string.open_to_resume) else error.reason()
        val action = if (blocked) {
            Notification.Action.Builder(null, context.getString(R.string.open), open).build()
        } else {
            val retry = PendingIntent.getForegroundService(
                context, 0,
                Intent(context, SlipstreamService::class.java).setAction(SlipstreamService.ACTION_RETRY),
                PendingIntent.FLAG_IMMUTABLE,
            )
            Notification.Action.Builder(null, context.getString(R.string.retry), retry).build()
        }
        manager.notify(
            NOTIFICATION_ID,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_sl_notify)
                .setCategory(Notification.CATEGORY_ERROR)
                .setContentTitle(((error as? UserError)?.title ?: wording(R.string.slipstream_failed)).text(context))
                .setContentText(reason?.text(context))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setActions(action)
                .build(),
        )
    }
}
