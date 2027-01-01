package io.github.cfraz89.slipstream

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import io.github.cfraz89.slipstream.hidden.ActivityTaskManager
import io.github.cfraz89.slipstream.hidden.Hidden
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/** Runs [changed] on [worker] at first and as any of Android's tasks change, until [stop]. In the shell server. */
class TaskWatch(private val worker: Executor, private val changed: () -> Unit) {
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

    /** As if they had changed. */
    fun look() {
        if (due.getAndSet(true)) return
        worker.execute {
            due.set(false)
            if (!stopped) changed()
        }
    }
}
