package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class RefreshedTest {
    private val loads = AtomicInteger()
    private val finished = AtomicInteger()

    /** A permit per load allowed to finish. */
    private val gate = Semaphore(0)
    private val failure = IllegalStateException("no")

    /** Loads "key#n", n counting loads; key "bad" throws. */
    private fun refreshed(staleMs: Long = 60_000) = Refreshed<String, String>("test", staleMs) { key ->
        val n = loads.incrementAndGet()
        try {
            assertTrue("load released", gate.tryAcquire(WAIT_MS, TimeUnit.MILLISECONDS))
            if (key == "bad") throw failure
            "$key#$n"
        } finally {
            finished.incrementAndGet()
        }
    }

    private fun await(what: String, check: () -> Boolean) {
        val end = System.currentTimeMillis() + WAIT_MS
        while (!check()) {
            assertTrue(what, System.currentTimeMillis() < end)
            Thread.sleep(POLL_MS)
        }
    }

    private fun Refreshed<String, String>.awaitValue(key: String, value: Loadable<String>) =
        await("$key gives $value") { get(key) == value }

    @Test
    fun loadingUntilTheLoadFinishes() {
        val r = refreshed()
        assertEquals(Loadable.Loading, r.get("a"))
        gate.release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
    }

    @Test
    fun oneLoadAtATime() {
        val r = refreshed()
        r.get("a")
        await("load started") { loads.get() == 1 }
        assertEquals(Loadable.Loading, r.get("a"))
        assertEquals(Loadable.Loading, r.get("a"))
        gate.release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
        assertEquals(1, loads.get())
    }

    @Test
    fun aFreshResultIsKept() {
        val r = refreshed()
        r.get("a")
        gate.release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
        Thread.sleep(POLL_MS * 2)
        assertEquals(Loadable.Loaded("a#1"), r.get("a"))
        assertEquals(1, loads.get())
    }

    @Test
    fun aStaleResultReloadsWhileStillGiven() {
        val r = refreshed(staleMs = STALE_MS)
        r.get("a")
        gate.release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
        Thread.sleep(STALE_MS * 2)
        assertEquals(Loadable.Loaded("a#1"), r.get("a"))
        await("reload started") { loads.get() == 2 }
        assertEquals(Loadable.Loaded("a#1"), r.get("a"))
        gate.release()
        r.awaitValue("a", Loadable.Loaded("a#2"))
    }

    @Test
    fun expireReloadsOnTheNextGet() {
        val r = refreshed()
        r.get("a")
        gate.release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
        r.expire()
        assertEquals(Loadable.Loaded("a#1"), r.get("a"))
        await("reload started") { loads.get() == 2 }
        gate.release()
        r.awaitValue("a", Loadable.Loaded("a#2"))
    }

    @Test
    fun aNewKeyIsLoadingAndALateOldLoadDoesNotAnswerForIt() {
        val r = refreshed()
        r.get("a")
        await("load started") { loads.get() == 1 }
        assertEquals(Loadable.Loading, r.get("b"))
        gate.release()
        await("b's load started unasked") { loads.get() == 2 }
        gate.release()
        await("b's load finished") { finished.get() == 2 }
        assertEquals(Loadable.Loaded("b#2"), r.get("b"))
        assertEquals(2, loads.get())
    }

    @Test
    fun aThrowingLoadFails() {
        val r = refreshed()
        r.get("bad")
        gate.release()
        r.awaitValue("bad", Loadable.Failed(failure))
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 10L
        const val STALE_MS = 100L
    }
}
