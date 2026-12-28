package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutsTest {
    private val dial = setOf(Input.UP, Input.DOWN, Input.BACK, Input.SELECT)

    private fun device(model: String? = null, maker: String? = null) = DeviceIdentity(null, null, model, maker)

    private fun ids(buttons: DeviceButtons) = (buttons as DeviceButtons.Unsure).candidates.map { it.id }

    @Test
    fun aKnownModelSettlesIt() {
        val known = Layouts.of(device("fa85"), null, null) as DeviceButtons.Known
        assertEquals("cfmoto-pad", known.layout.id)
        assertEquals(DeviceButtons.By.MODEL, known.by)
    }

    @Test
    fun declaringTheSameButtonsMakesAKnownPadACandidateLikeliestFromItsMaker() {
        assertEquals(listOf("knob", "ring", "cfmoto-pad"), ids(Layouts.of(device("Linux"), dial, null)))
        assertEquals(listOf("cfmoto-pad", "knob", "ring"), ids(Layouts.of(device("FA90", "CFMOTO"), dial, null)))
    }

    @Test
    fun fourArrowsCanOnlyBeADpad() {
        val known = Layouts.of(device(), Input.entries.toSet(), null) as DeviceButtons.Known
        assertEquals("ring", known.layout.id)
        assertEquals(DeviceButtons.By.INPUTS, known.by)
    }

    @Test
    fun theUsersChoiceWinsWhileItFits() {
        val chosen = Layouts.of(device("FA85"), dial, "ring") as DeviceButtons.Known
        assertEquals("ring", chosen.layout.id)
        assertEquals(DeviceButtons.By.USER, chosen.by)
        assertEquals(DeviceButtons.By.INPUTS, (Layouts.of(device(), Input.entries.toSet(), "cfmoto-pad") as DeviceButtons.Known).by)
    }

    @Test
    fun noButtonsIsKnownOnlyOnceTheDeviceHasSaid() {
        assertEquals(DeviceButtons.Unheard, Layouts.of(device(), null, null))
        assertEquals(DeviceButtons.None, Layouts.of(device(), emptySet(), null))
    }

    @Test
    fun trackButtonsDontTellWhichPadItIs() {
        assertEquals(listOf("cfmoto-pad", "knob", "ring"), ids(Layouts.of(device("FA90", "CFMOTO"), dial + Input.TRACKS, null)))
        assertEquals(DeviceButtons.None, Layouts.of(device(), Input.TRACKS, null))
    }
}
