package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavbarLookTest {
    private data class Facts(
        val covered: Boolean, val full: Boolean, val immersive: Boolean, val vertical: Boolean,
        val grips: Boolean, val revealed: Boolean, val focused: Boolean,
    ) {
        fun look() = NavbarLook.of(covered, full, immersive, vertical, grips, revealed, focused)
    }

    private val every = (0 until 128).map { bits ->
        fun bit(i: Int) = bits shr i and 1 == 1
        Facts(bit(0), bit(1), bit(2), bit(3), bit(4), bit(5), bit(6))
    }

    @Test
    fun flatOverAnAppOrALoneFullApp() = every.forEach {
        assertEquals("$it", it.covered || it.full, it.look().flat)
    }

    @Test
    fun solidWhenFlatAndImmersiveOrVertical() = every.forEach {
        assertEquals("$it", (it.covered || it.full) && (it.immersive || it.vertical), it.look().solid)
    }

    @Test
    fun collapsedOnlyWhenGripsFlatImmersiveUnrevealedUnfocused() = every.forEach {
        val expected = it.grips && (it.covered || it.full) && it.immersive && !it.revealed && !it.focused
        assertEquals("$it", expected, it.look().collapsed)
    }

    @Test
    fun overHome() {
        val look = Facts(false, false, true, true, true, false, false).look()
        assertEquals(NavbarLook(flat = false, solid = false, collapsed = false), look)
    }

    @Test
    fun immersiveAppCollapsesIt() {
        assertTrue(Facts(true, false, true, false, true, false, false).look().collapsed)
    }

    @Test
    fun revealOrFocusHoldsItOpen() {
        assertFalse(Facts(true, false, true, false, true, true, false).look().collapsed)
        assertFalse(Facts(true, false, true, false, true, false, true).look().collapsed)
    }

    @Test
    fun noGripsNoCollapse() {
        assertFalse(Facts(true, true, true, true, false, false, false).look().collapsed)
    }

    @Test
    fun verticalBarIsSolidOverANonImmersiveApp() {
        assertTrue(Facts(true, false, false, true, true, false, false).look().solid)
        assertFalse(Facts(true, false, false, false, true, false, false).look().solid)
    }
}
