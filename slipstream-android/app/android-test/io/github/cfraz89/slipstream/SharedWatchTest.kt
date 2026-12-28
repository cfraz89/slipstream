package io.github.cfraz89.slipstream

import android.os.Handler
import android.os.HandlerThread
import androidx.compose.runtime.mutableIntStateOf
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** With no UI in the process, as when the service starts at boot. */
@RunWith(AndroidJUnit4::class)
class SharedWatchTest {
    private val thread = HandlerThread("watch").apply { start() }
    private val state = shared { mutableIntStateOf(0) }
    private val seen = LinkedBlockingQueue<Pair<Int, Thread>>()
    private val watch = SharedWatch(Handler(thread.looper), { state.intValue }) { seen += state.intValue to Thread.currentThread() }

    @After
    fun stop() {
        watch.stop()
        thread.quitSafely()
    }

    @Test
    fun hearsEachChangeOnItsHandler() {
        assertEquals(0 to thread, next())
        state.intValue = 1
        assertEquals(1 to thread, next())
        state.intValue = 2
        assertEquals(2 to thread, next())
    }

    @Test
    fun quietOtherwise() {
        assertEquals(0 to thread, next())
        state.intValue = 0
        assertNull(seen.poll(QUIET_MS, TimeUnit.MILLISECONDS))
        watch.stop()
        state.intValue = 1
        assertNull(seen.poll(QUIET_MS, TimeUnit.MILLISECONDS))
    }

    private fun next() = seen.poll(5, TimeUnit.SECONDS)

    private companion object {
        const val QUIET_MS = 500L
    }
}
