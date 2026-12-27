package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HoldTest {
    private val hold = Hold("00:11:22:33:44:55", until = 10_000L)
    private val holdMs = 60_000L

    @Test
    fun projectingRenewsIt() {
        assertEquals(Hold("00:11:22:33:44:55", 5_000L + holdMs), hold.next(5_000L, true, holdMs))
    }

    @Test
    fun projectingRenewsEvenAnExpiredOne() {
        assertEquals(Hold("00:11:22:33:44:55", 20_000L + holdMs), hold.next(20_000L, true, holdMs))
    }

    @Test
    fun itLapsesAtItsTime() {
        assertNull(hold.next(10_000L, false, holdMs))
        assertNull(hold.next(20_000L, false, holdMs))
    }

    @Test
    fun otherwiseItStands() {
        assertEquals(hold, hold.next(9_999L, false, holdMs))
    }
}
