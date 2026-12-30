package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UntilGoneTest {
    private val linked = UntilGone("AA:BB:CC:DD:EE:FF")
    private val away = linked.copy(unlinkedAt = 10_000L)
    private val goneMs = 30_000L

    @Test
    fun itHoldsWhileTheDeviceIsLinked() {
        assertEquals(linked, linked.next(500_000L, true, goneMs))
        assertNull(linked.endsIn(500_000L, goneMs))
    }

    @Test
    fun theWaitStartsAsItUnlinks() {
        assertEquals(away, linked.next(10_000L, false, goneMs))
        assertEquals(30_000L, away.endsIn(10_000L, goneMs))
    }

    @Test
    fun relinkingStraightAwayStartsItOver() {
        assertEquals(away, away.next(20_000L, false, goneMs))
        assertEquals(linked, away.next(21_000L, true, goneMs))
    }

    @Test
    fun itEndsOnceTheDeviceHasBeenGone() {
        assertEquals(away, away.next(39_999L, false, goneMs))
        assertEquals(1L, away.endsIn(39_999L, goneMs))
        assertNull(away.next(40_000L, false, goneMs))
    }

    @Test
    fun itIsForOnlyThatDevice() {
        assertTrue(away.isFor("aa:bb:cc:dd:ee:ff"))
        assertFalse(away.isFor("00:11:22:33:44:55"))
    }
}
