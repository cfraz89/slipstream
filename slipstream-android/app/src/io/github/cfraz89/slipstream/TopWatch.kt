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

/** Tells [listener] the [top] app, at first and as it changes, until [stop] or its process dies. In the shell server. */
class TopWatch(private val worker: Executor, private val top: () -> String?, private val listener: ITopListener) {
    private var told: String? = null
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

    private fun look() {
        if (due.getAndSet(true)) return
        worker.execute {
            due.set(false)
            if (stopped) return@execute
            val app = top()
            if (app == told) return@execute
            told = app
            try {
                listener.topChanged(app)
            } catch (e: RemoteException) {
                Log.i("slipstream", "The top app's listener is gone: ${e.message}")
                stop()
            }
        }
    }
}
