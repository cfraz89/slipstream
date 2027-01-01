package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.PadPress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwitchgearTypeTest {
    private val dial = setOf(Input.UP, Input.DOWN, Input.BACK, Input.SELECT)

    private fun device(model: String? = null, maker: String? = null) = DeviceIdentity(null, null, model, maker)

    private fun ids(switchgear: DeviceSwitchgear) = (switchgear as DeviceSwitchgear.Unsure).candidates.map { it.id }

    @Test
    fun aKnownModelSettlesIt() {
        assertEquals(
            DeviceSwitchgear.Known(SwitchgearType.CfmotoPad, DeviceSwitchgear.By.MODEL),
            SwitchgearType.of(device("fa85"), null, null),
        )
    }

    @Test
    fun declaringTheSameButtonsMakesAKnownPadACandidateLikeliestFromItsMaker() {
        assertEquals(listOf("knob", "ring", "cfmoto-pad"), ids(SwitchgearType.of(device("Linux"), dial, null)))
        assertEquals(listOf("cfmoto-pad", "knob", "ring"), ids(SwitchgearType.of(device("FA90", "CFMOTO"), dial, null)))
    }

    @Test
    fun fourArrowsCanOnlyBeADpad() {
        val known = SwitchgearType.of(device(), Input.entries.toSet(), null) as DeviceSwitchgear.Known
        assertEquals("ring", known.type.id)
        assertEquals(DeviceSwitchgear.By.INPUTS, known.by)
    }

    @Test
    fun theUsersChoiceWinsWhileItFits() {
        val chosen = SwitchgearType.of(device("FA85"), dial, "ring") as DeviceSwitchgear.Known
        assertEquals("ring", chosen.type.id)
        assertEquals(DeviceSwitchgear.By.USER, chosen.by)
        val unfit = SwitchgearType.of(device(), Input.entries.toSet(), "cfmoto-pad") as DeviceSwitchgear.Known
        assertEquals(DeviceSwitchgear.By.INPUTS, unfit.by)
    }

    @Test
    fun noButtonsIsKnownOnlyOnceTheDeviceHasSaid() {
        assertEquals(DeviceSwitchgear.Unheard, SwitchgearType.of(device(), null, null))
        assertEquals(DeviceSwitchgear.None, SwitchgearType.of(device(), emptySet(), null))
    }

    @Test
    fun trackButtonsDontTellWhichPadItIs() {
        assertEquals(listOf("cfmoto-pad", "knob", "ring"), ids(SwitchgearType.of(device("FA90", "CFMOTO"), dial + Input.TRACKS, null)))
        assertEquals(DeviceSwitchgear.None, SwitchgearType.of(device(), Input.TRACKS, null))
    }

    @Test
    fun buttonsNotOnThePadAreBesideIt() {
        val type = SwitchgearType.Dial(dial)
        assertTrue(type.layout is SwitchgearLayout.Dial)
        assertEquals(listOf(Input.BACK), type.layout.beside)
        assertEquals(R.string.turn_left, type.title(Input.UP))
        assertEquals(R.string.back, type.title(Input.BACK))
    }

    @Test
    fun buttonsCanBeHeldUnlessTheirTypeSaysNot() {
        fun held(type: SwitchgearType) = type.layout.inputs.filter(type::canHold).toSet()
        assertEquals(Input.entries.toSet(), held(SwitchgearType.any))
        assertEquals(setOf(Input.VOICE), held(SwitchgearType.CfmotoPad))
        assertEquals(setOf(Input.SELECT, Input.BACK), held(SwitchgearType.Dial(dial)))
        assertEquals(listOf(Gesture.PRESS, Gesture.TWICE), SwitchgearType.CfmotoPad.gestures(Input.SELECT))
        assertEquals(Gesture.entries, SwitchgearType.CfmotoPad.gestures(Input.VOICE))
    }

    @Test
    fun aHoldTheButtonCantDoIsntOffered() {
        val mode = Mapping.Custom("m", "m", longPress = mapOf(Input.BACK to Action.VOICE))
        val held = ButtonPress(Input.BACK, Gesture.HOLD)
        val pad = Controls(SwitchgearType.CfmotoPad, listOf(mode), held)
        assertEquals(pad.type.dashDefault, pad.dashPress)
        assertNull(pad.press(mode, Action.VOICE))
        assertEquals(PadLabel(wording(R.string.action_nothing)), pad.label(mode, Input.BACK))
        val dial = Controls(SwitchgearType.Dial(dial), listOf(mode), held)
        val hold = wording(R.string.gesture_hold, Wording.Lowercase(wording(R.string.back)))
        assertEquals(PadPress(hold, null, Gesture.HOLD), dial.opener)
    }
}
