package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerStatsTest {
    @Test
    fun eachTakeStartsAfresh() {
        val stats = ServerStats()
        stats.checked(40)
        stats.checked(12)
        stats.refused()
        assertEquals("slowest task check 40 ms, 1 touches refused", stats.take())
        assertEquals("slowest task check 0 ms, 0 touches refused", stats.take())
    }
}
