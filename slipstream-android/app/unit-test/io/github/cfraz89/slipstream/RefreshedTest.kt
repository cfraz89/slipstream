package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class RefreshedTest {
    private val loads = AtomicInteger()
    private val finished = AtomicInteger()

    /** Per key, a permit per load allowed to finish. */
    private val gates = ConcurrentHashMap<String, Semaphore>()
    private val failure = IllegalStateException("no")

    private fun gate(key: String) = gates.computeIfAbsent(key) { Semaphore(0) }

    private fun release(key: String = "a") = gate(key).release()

    /** Loads "key#n", n counting loads; key "bad" throws. */
    private fun refreshed(staleMs: Long = 60_000) = Refreshed<String, String>("test", staleMs) { key ->
        val n = loads.incrementAndGet()
        try {
            assertTrue("load released", gate(key).tryAcquire(WAIT_MS, TimeUnit.MILLISECONDS))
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

    /** [key]'s value once [finishedLoads] loads are done, checking every get on the way gives [key]'s own. */
    private fun Refreshed<String, String>.settle(key: String, finishedLoads: Int): Loadable<String> {
        await("$finishedLoads loads finished") {
            val value = get(key)
            assertTrue("$key gave $value", value.getOrNull()?.startsWith("$key#") ?: true)
            finished.get() == finishedLoads
        }
        return get(key)
    }

    @Test
    fun loadingUntilTheLoadFinishes() {
        val r = refreshed()
        assertEquals(Loadable.Loading, r.get("a"))
        release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
    }

    @Test
    fun oneLoadAtATime() {
        val r = refreshed()
        r.get("a")
        await("load started") { loads.get() == 1 }
        assertEquals(Loadable.Loading, r.get("a"))
        assertEquals(Loadable.Loading, r.get("a"))
        release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
        assertEquals(1, loads.get())
    }

    @Test
    fun aFreshResultIsKept() {
        val r = refreshed()
        r.get("a")
        release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
        Thread.sleep(POLL_MS * 2)
        assertEquals(Loadable.Loaded("a#1"), r.get("a"))
        assertEquals(1, loads.get())
    }

    @Test
    fun aStaleResultReloadsWhileStillGiven() {
        val r = refreshed(staleMs = STALE_MS)
        r.get("a")
        release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
        Thread.sleep(STALE_MS * 2)
        assertEquals(Loadable.Loaded("a#1"), r.get("a"))
        await("reload started") { loads.get() == 2 }
        assertEquals(Loadable.Loaded("a#1"), r.get("a"))
        release()
        r.awaitValue("a", Loadable.Loaded("a#2"))
    }

    @Test
    fun expireReloadsOnTheNextGet() {
        val r = refreshed()
        r.get("a")
        release()
        r.awaitValue("a", Loadable.Loaded("a#1"))
        r.expire()
        assertEquals(Loadable.Loaded("a#1"), r.get("a"))
        await("reload started") { loads.get() == 2 }
        release()
        r.awaitValue("a", Loadable.Loaded("a#2"))
    }

    @Test
    fun aNewKeyLoadsAtOnceAndALateOldLoadIsDropped() {
        val r = refreshed()
        r.get("a")
        assertEquals(Loadable.Loading, r.get("b"))
        await("b's load started with a's held") { loads.get() == 2 }
        release("b")
        r.awaitValue("b", Loadable.Loaded("b#2"))
        release("a")
        assertEquals(Loadable.Loaded("b#2"), r.settle("b", finishedLoads = 2))
    }

    @Test
    fun aNewKeyIsUnaffectedWhicheverLoadFinishesFirst() {
        val r = refreshed()
        r.get("a")
        assertEquals(Loadable.Loading, r.get("b"))
        await("both loads started") { loads.get() == 2 }
        release("a")
        await("a's load finished") { finished.get() == 1 }
        assertEquals(Loadable.Loading, r.get("b"))
        release("b")
        assertEquals(Loadable.Loaded("b#2"), r.settle("b", finishedLoads = 2))
    }

    @Test
    fun goingBackToAKeyEndsWithItsOwnValue() {
        val r = refreshed()
        r.get("a")
        r.get("b")
        assertEquals(Loadable.Loading, r.get("a"))
        await("three loads started") { loads.get() == 3 }
        release("b")
        release("a")
        release("a")
        val value = r.settle("a", finishedLoads = 3)
        assertTrue("a ends with $value", value.getOrNull()?.startsWith("a#") == true)
        assertEquals(3, loads.get())
    }

    @Test
    fun aThrowingLoadFails() {
        val r = refreshed()
        r.get("bad")
        release("bad")
        r.awaitValue("bad", Loadable.Failed(failure))
    }

    private companion object {
        const val WAIT_MS = 5_000L
        const val POLL_MS = 10L
        const val STALE_MS = 100L
    }
}
