package io.github.cfraz89.slipstream

import android.os.RemoteException
import android.util.Log
import java.util.concurrent.Executor

/**
 * [read]s the display as its tasks change, on [worker], telling [listener] what's new until [stop]
 * or its process dies. In the shell server.
 */
class SeenWatch(worker: Executor, private val read: () -> Seen, private val listener: ISeenListener) {
    private var told: Seen? = null
    private val tasks = TaskWatch(worker, ::tell)

    fun start() = tasks.start()

    fun stop() = tasks.stop()

    fun look() = tasks.look()

    private fun tell() {
        try {
            val seen = read()
            if (seen == told) return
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
