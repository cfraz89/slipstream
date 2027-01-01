package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningTest {
    @Test
    fun anAppWithATaskOnTheDisplayIsRaised() {
        assertEquals(Opening.RAISE, Opening.of(true, null, 10_000, 5_000))
        assertEquals(Opening.RAISE, Opening.of(true, 9_000, 10_000, 5_000))
    }

    @Test
    fun anAppJustLaunchedIsLeftToStart() = assertEquals(Opening.STARTING, Opening.of(false, 6_000, 10_000, 5_000))

    @Test
    fun otherwiseItLaunches() {
        assertEquals(Opening.LAUNCH, Opening.of(false, null, 10_000, 5_000))
        assertEquals(Opening.LAUNCH, Opening.of(false, 5_000, 10_000, 5_000))
    }
}
