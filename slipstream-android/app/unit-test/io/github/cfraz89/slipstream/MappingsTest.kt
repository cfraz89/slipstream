package io.github.cfraz89.slipstream

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MappingsTest {
    private val context get() = RuntimeEnvironment.getApplication()

    /** Each test's devices are its alone, as [Mappings] outlives them. */
    private fun cfmoto(address: String): String {
        Mappings.identified(context, DeviceIdentity(null, null, "FA85", null, address = address))
        return address
    }

    private fun names(address: String) = Mappings.controls(context, address).modes.map { it.name }

    @Test
    fun theCfmotoStartsWithItsFactoryMappingAndHoldsForTheDpad() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:01"))
        val (navigate, dpad) = controls.modes
        assertEquals(listOf("Navigate", "D-pad"), controls.modes.map { it.name })
        fun does(mode: Mapping) = listOf(controls.pad.up, controls.pad.right, controls.pad.down, controls.pad.left, controls.pad.centre)
            .map { mode.action(it!!) }
        assertEquals(listOf(Action.PREVIOUS, Action.SELECT, Action.NEXT, Action.BACK, Action.OVERLAY), does(navigate))
        assertEquals(listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), does(dpad))
        for (mode in controls.modes) assertEquals(Action.MODE, controls.pressed(mode).longPress[controls.pad.centre])
        assertEquals(dpad, controls.after(navigate))
        assertEquals(navigate, controls.after(dpad))
        assertEquals("Middle", controls.opener)
    }

    @Test
    fun theOverlayTakesTheCfmotoPadByPlaceInEveryMode() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:02"))
        assertEquals(
            listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.OVERLAY),
            listOf(Input.UP, Input.SELECT, Input.DOWN, Input.BACK, Input.VOICE).map(controls.overlay::action),
        )
        assertEquals(Action.MODE, controls.overlay.longPress[Input.VOICE])
    }

    @Test
    fun aMiddleThatSelectsIsHeldForTheOverlaysNextMenu() {
        val controls = Controls(Pad.ALL, listOf(Mappings.direct))
        assertEquals(Action.SELECT, controls.overlay.action(Input.SELECT))
        assertEquals(Action.OVERLAY, controls.overlay.longPress[Input.SELECT])
    }

    @Test
    fun changingABuiltInModeKeepsItsPlaceUntilReset() {
        val address = cfmoto("00:00:00:00:01:03")
        val dpad = Mappings.controls(context, address).modes[1]
        val changed = Mappings.change(context, address, dpad, dpad.copy(name = "Maps"))
        assertFalse(changed.builtIn)
        assertEquals(listOf("Navigate", "Maps"), names(address))
        assertEquals(changed, Mappings.change(context, address, changed, changed))
        Mappings.reset(context, address, changed)
        assertEquals(listOf("Navigate", "D-pad"), names(address))
    }

    @Test
    fun oneModeLeavesTheMiddlesHoldToIt() {
        val address = cfmoto("00:00:00:00:01:04")
        val controls = Mappings.controls(context, address)
        Mappings.setModes(context, address, controls.modes.drop(1))
        val alone = Mappings.controls(context, address)
        assertFalse(alone.switches)
        assertEquals(Action.OVERLAY, alone.pressed(alone.modes[0]).longPress[Input.VOICE])
        assertEquals("Middle held", alone.opener)
        assertEquals(listOf("Navigate"), Mappings.addable(context, address).map { it.name })
    }

    @Test
    fun aModeDeletedElsewhereIsSkipped() {
        val address = cfmoto("00:00:00:00:01:05")
        val added = Mappings.add(context, address, Mappings.direct, "Third")
        assertEquals(listOf("Navigate", "D-pad", "Third"), names(address))
        Mappings.delete(context, added.id)
        assertEquals(listOf("Navigate", "D-pad"), names(address))
    }

    @Test
    fun onlyTheInputsADeviceDeclaresAreOffered() {
        val address = "00:00:00:00:01:06"
        assertEquals(Pad.ALL, Mappings.pad(context, address))
        Mappings.declared(context, address, intArrayOf(23, 4, 19, 20, 126))
        assertEquals(
            Pad(Input.UP, Input.DOWN, null, null, Input.SELECT, listOf(Input.BACK, Input.VOICE)),
            Mappings.pad(context, address),
        )
        Mappings.declared(context, address, intArrayOf(126))
        assertNull(Mappings.pad(context, address))
    }

    @Test
    fun aMappingChosenBeforeModesComesFirst() {
        val address = "00:00:00:00:01:07"
        val prefs = Profiles.prefsOf(context, Profiles.default(context).id)
        prefs.edit().putString("mapping", "cfmoto-1000mtx-dpad").putString("unit", """{"model":"FA85","address":"$address"}""").apply()
        // The default profile's choice goes to devices with none.
        Devices.setEnabled(context, address, "Bike", true)
        assertEquals(listOf("D-pad", "Navigate"), names(address))
    }

    @Test
    fun homeSavedInACustomMappingOpensTheOverlay() {
        assertEquals(Action.OVERLAY, Action.saved("HOME"))
        assertEquals(Action.BACK, Action.saved("BACK"))
        assertNull(Action.saved("NAVBAR"))
    }

    @Test
    fun eachAppKeepsItsModeAndNewOnesGetTheFirst() {
        val address = cfmoto("00:00:00:00:01:08")
        val controls = Mappings.controls(context, address)
        fun mode(app: String?) = Modes.current(context, controls, app).name
        assertEquals("Navigate", mode("maps"))
        Modes.next(context, "maps")
        assertEquals("D-pad", mode("maps"))
        assertTrue(Modes.changed)
        assertEquals("Navigate", mode("music"))
        Modes.entered(context, "music")
        assertFalse(Modes.changed)
        Modes.entered(context, "maps")
        assertTrue(Modes.changed)
        Modes.next(context, "maps")
        assertEquals("Navigate", mode("maps"))
    }
}
