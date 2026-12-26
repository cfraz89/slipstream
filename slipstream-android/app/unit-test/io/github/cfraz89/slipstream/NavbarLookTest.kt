package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavbarLookTest {
    private data class Facts(
        val covered: Boolean = false, val immersive: Boolean = false, val grips: Boolean = false,
        val revealed: Boolean = false, val overlay: Boolean = false,
    ) {
        fun look() = NavbarLook.of(covered, immersive, grips, revealed, overlay)
    }

    private val every = (0 until 32).map { bits ->
        fun bit(i: Int) = bits shr i and 1 == 1
        Facts(bit(0), bit(1), bit(2), bit(3), bit(4))
    }

    @Test
    fun flatOnlyAgainstAnApp() = every.forEach {
        assertEquals("$it", it.covered && !it.overlay, it.look().flat)
    }

    @Test
    fun collapsedOnlyWhenGripsFlatImmersiveUnrevealed() = every.forEach {
        val expected = it.grips && it.covered && !it.overlay && it.immersive && !it.revealed
        assertEquals("$it", expected, it.look().collapsed)
    }

    @Test
    fun immersiveAppCollapsesIt() {
        assertTrue(Facts(covered = true, immersive = true, grips = true).look().collapsed)
    }

    @Test
    fun aRevealOrTheOverlayHoldsItOpen() {
        assertFalse(Facts(covered = true, immersive = true, grips = true, revealed = true).look().collapsed)
        assertFalse(Facts(covered = true, immersive = true, grips = true, overlay = true).look().collapsed)
    }
}
