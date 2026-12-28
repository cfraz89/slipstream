package io.github.cfraz89.slipstream

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import android.util.Log
import io.github.cfraz89.slipstream.hidden.ActivityTaskManager
import io.github.cfraz89.slipstream.hidden.Hidden
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [read]s the display as its tasks change, on [worker], telling [listener] what's new until [stop]
 * or its process dies. In the shell server.
 */
class SeenWatch(private val worker: Executor, private val read: () -> Seen, private val listener: ISeenListener) {
    private var told: Seen? = null
    private val due = AtomicBoolean()
    @Volatile private var stopped = false

    /** An ITaskStackListener. Any call is a change: they differ by Android version. */
    private val tasks = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in IBinder.FIRST_CALL_TRANSACTION..IBinder.LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
            look()
            return true
        }
    }

    private val events = Hidden.type("android.app.ITaskStackListener\$Stub")
        .getMethod("asInterface", IBinder::class.java).invoke(null, tasks)!!

    fun start() {
        ActivityTaskManager.getService().registerTaskStackListener(events)
        look()
    }

    fun stop() {
        if (stopped) return
        stopped = true
        ActivityTaskManager.getService().unregisterTaskStackListener(events)
    }

    fun look() {
        if (due.getAndSet(true)) return
        worker.execute {
            due.set(false)
            if (stopped) return@execute
            try {
                val seen = read()
                if (seen == told) return@execute
                told = seen
                listener.seen(seen.top, seen.covered, seen.immersive, seen.recent.toTypedArray())
            } catch (e: RemoteException) {
                Log.i("slipstream", "The display's listener is gone: ${e.message}")
                stop()
            } catch (e: RuntimeException) {
                Log.w("slipstream", "Couldn't read what's on the display", e)
            }
        }
    }
}
