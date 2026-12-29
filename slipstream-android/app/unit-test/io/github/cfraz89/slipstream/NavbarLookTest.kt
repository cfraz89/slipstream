package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavbarLookTest {
    private data class Facts(
        val covered: Boolean = false, val immersive: Boolean = false, val grips: Boolean = false,
        val revealed: Boolean = false, val dash: Boolean = false,
    ) {
        fun look(kind: Navbar.Kind) = NavbarLook.of(kind, covered, immersive, grips, revealed, dash)
        val navbar get() = look(Navbar.Kind.NAVBAR)
        val status get() = look(Navbar.Kind.STATUS)
    }

    private val every = (0 until 32).map { bits ->
        fun bit(i: Int) = bits shr i and 1 == 1
        Facts(bit(0), bit(1), bit(2), bit(3), bit(4))
    }

    @Test
    fun flatOnlyAgainstAnApp() = every.forEach {
        assertEquals("$it", it.covered, it.navbar.flat)
        assertEquals("$it", it.covered && !it.dash, it.status.flat)
    }

    @Test
    fun collapsedOnlyWhenGripsFlatImmersiveUnrevealed() = every.forEach {
        for (look in listOf(it.navbar, it.status)) {
            assertEquals("$it", it.grips && look.flat && it.immersive && !it.revealed, look.collapsed)
        }
    }

    @Test
    fun theDashHidesOnlyTheNavbarAndHomeAlwaysHasIt() = every.forEach {
        assertEquals("$it", it.dash || !it.covered, it.navbar.hidden)
        assertFalse("$it", it.status.hidden)
    }

    @Test
    fun theNavbarFadesAsItWas() = every.forEach {
        assertEquals("$it", it.copy(dash = false).navbar.copy(hidden = false), it.navbar.copy(hidden = false))
    }

    @Test
    fun immersiveAppCollapsesThem() {
        val facts = Facts(covered = true, immersive = true, grips = true)
        assertTrue(facts.navbar.collapsed)
        assertTrue(facts.status.collapsed)
    }

    @Test
    fun aRevealHoldsThemOpenAndTheDashTheStatusBar() {
        val facts = Facts(covered = true, immersive = true, grips = true)
        assertFalse(facts.copy(revealed = true).navbar.collapsed)
        assertFalse(facts.copy(revealed = true).status.collapsed)
        assertFalse(facts.copy(dash = true).status.collapsed)
    }
}
