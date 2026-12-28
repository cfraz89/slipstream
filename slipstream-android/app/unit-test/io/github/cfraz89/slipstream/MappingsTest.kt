package io.github.cfraz89.slipstream

import android.app.Application
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.HomeOverlay
import io.github.cfraz89.slipstream.launcher.OverlayKey
import io.github.cfraz89.slipstream.launcher.PadPress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private fun Controls.does(mode: Mapping) = PadPlace.entries.map { mode.action(layout.places.getValue(it)) }

    @Test
    fun theCfmotoStartsWithItsFactoryMappingAndHasADpad() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:01"))
        val (standard, dpad) = controls.modes
        assertEquals(listOf("Standard", "D-pad"), controls.modes.map { it.name })
        assertEquals(listOf(Action.PREVIOUS, Action.SELECT, Action.NEXT, Action.BACK, Action.OVERLAY), controls.does(standard))
        assertEquals(listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), controls.does(dpad))
        assertEquals(dpad, controls.after(standard))
        assertEquals(standard, controls.after(dpad))
        assertEquals(PadPress("Middle", PadPlace.MIDDLE), controls.opener(standard))
        assertEquals(PadPress("Hold middle", PadPlace.MIDDLE, Gesture.HOLD), controls.opener(dpad))
        assertEquals(setOf(PadPlace.UP, PadPlace.DOWN), controls.moves(standard))
        assertEquals(PadPlace.entries.toSet() - PadPlace.MIDDLE, controls.moves(dpad))
        assertEquals(PadLabel("Select", listOf("Hold: Overlay")), controls.labels(dpad)[PadPlace.MIDDLE])
    }

    @Test
    fun theOverlaysButtonsFollowTheMode() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:02"))
        val (standard, dpad) = controls.modes.map(controls::overlay)
        assertEquals(listOf(Action.UP, Action.SELECT, Action.DOWN, Action.BACK, Action.OVERLAY), controls.does(standard))
        assertEquals(emptyMap<Input, Action>(), standard.longPress)
        assertEquals(listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), controls.does(dpad))
        // What opened it closes it.
        assertEquals(mapOf(Input.VOICE to Action.BACK), dpad.longPress)
    }

    @Test
    fun theOverlayKnowsThePressForEachOfItsKeys() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:09"))
        fun titles(mode: Mapping) = Overlay.pad(context, controls, mode)!!.keys.mapValues { it.value.title }
        assertEquals(
            mapOf(OverlayKey.UP to "Up", OverlayKey.DOWN to "Down", OverlayKey.IN to "Right", OverlayKey.OUT to "Left", OverlayKey.NEXT_MENU to "Middle"),
            titles(controls.modes[0]),
        )
        assertEquals(
            mapOf(
                OverlayKey.UP to "Up", OverlayKey.DOWN to "Down", OverlayKey.PREVIOUS_MENU to "Left", OverlayKey.NEXT_MENU to "Right",
                OverlayKey.IN to "Middle", OverlayKey.OUT to "Hold middle",
            ),
            titles(controls.modes[1]),
        )
    }

    @Test
    fun withoutLeftAndRightWhatOpensItGoesRoundTheMenus() {
        val address = "00:00:00:00:01:0A"
        Mappings.declared(context, address, intArrayOf(19, 20, 23, 3))
        val controls = Mappings.controls(context, address)
        assertEquals("knob", controls.layout.id)
        assertEquals(PadPlace.MIDDLE, controls.opener(controls.modes.first())?.place)
        val overlay = controls.overlay(controls.modes.first())
        assertEquals(Action.SELECT, overlay.action(Input.SELECT))
        assertEquals(Action.OVERLAY, overlay.longPress[Input.SELECT])
        assertEquals(Action.OVERLAY, overlay.action(Input.HOME))
    }

    @Test
    fun pressingADialTwiceOpensTheOverlayThenGoesRoundTheMenus() {
        val address = "00:00:00:00:01:0C"
        Mappings.declared(context, address, intArrayOf(23, 19, 20, 79, 6, 87, 88))
        val controls = Mappings.controls(context, address)
        val mode = controls.modes.single()
        assertEquals("Standard", mode.name)
        assertEquals(PadPress("Press twice", PadPlace.MIDDLE, Gesture.TWICE), controls.opener(mode))
        assertEquals(PadLabel("Select", listOf("Twice: Overlay")), controls.labels(mode)[PadPlace.MIDDLE])
        val overlay = controls.overlay(mode)
        assertEquals(Action.SELECT, overlay.action(Input.SELECT))
        assertEquals(Action.OVERLAY, overlay.doublePress[Input.SELECT])
        assertEquals(
            mapOf(
                OverlayKey.UP to PadPress("Turn left", PadPlace.LEFT), OverlayKey.DOWN to PadPress("Turn right", PadPlace.RIGHT),
                OverlayKey.IN to PadPress("Press", PadPlace.MIDDLE), OverlayKey.NEXT_MENU to PadPress("Press twice", PadPlace.MIDDLE, Gesture.TWICE),
            ),
            Overlay.pad(context, controls, mode)!!.keys,
        )
    }

    @Test
    fun trackButtonsSkipTracksUntilMapped() {
        val address = "00:00:00:00:01:0D"
        Mappings.declared(context, address, intArrayOf(23, 19, 20, 87, 88))
        val controls = Mappings.controls(context, address)
        val mode = controls.modes.single()
        assertEquals(listOf(Input.VOICE, Input.PREVIOUS_TRACK, Input.NEXT_TRACK), controls.layout.buttons)
        assertEquals(Action.NEXT_TRACK, mode.action(Input.NEXT_TRACK))
        assertEquals(Action.NEXT_TRACK, controls.overlay(mode).action(Input.NEXT_TRACK))
        Mappings.change(context, address, mode, mode.copy(actions = mode.actions + (Input.NEXT_TRACK to Action.NONE)))
        val changed = Mappings.controls(context, address).modes.single()
        assertEquals(Action.NONE, changed.action(Input.NEXT_TRACK))
        assertEquals(Action.PREVIOUS_TRACK, changed.action(Input.PREVIOUS_TRACK))
    }

    @Test
    fun changingABuiltInModeKeepsItsPlaceUntilReset() {
        val address = cfmoto("00:00:00:00:01:03")
        val dpad = Mappings.controls(context, address).modes[1]
        val changed = Mappings.change(context, address, dpad, dpad.copy(name = "Maps"))
        assertFalse(changed.builtIn)
        assertEquals(listOf("Standard", "Maps"), names(address))
        assertEquals(changed, Mappings.change(context, address, changed, changed))
        Mappings.reset(context, address, changed)
        assertEquals(listOf("Standard", "D-pad"), names(address))
    }

    @Test
    fun aModeTakenOffCanBeAddedBack() {
        val address = cfmoto("00:00:00:00:01:04")
        Mappings.setModes(context, address, Mappings.controls(context, address).modes.drop(1))
        assertEquals(listOf("D-pad"), names(address))
        assertEquals(listOf("Standard"), Mappings.addable(context, address).map { it.name })
    }

    @Test
    fun aModeDeletedElsewhereIsSkipped() {
        val address = cfmoto("00:00:00:00:01:05")
        val added = Mappings.add(context, address, Mappings.controls(context, address).modes[0], "Third")
        assertEquals(listOf("Standard", "D-pad", "Third"), names(address))
        Mappings.delete(context, added.id)
        assertEquals(listOf("Standard", "D-pad"), names(address))
    }

    @Test
    fun aChosenLayoutBringsItsModesAndOnlySuitableCustomOnes() {
        val address = "00:00:00:00:01:06"
        Mappings.declared(context, address, intArrayOf(23, 4, 19, 20, 126))
        val added = Mappings.add(context, address, Mappings.controls(context, address).modes[0], "Mine")
        assertEquals("knob", added.layout)
        val pad = Mappings.layouts(context, address).first { it.id == "cfmoto-pad" }
        Mappings.chooseLayout(context, address, pad)
        assertEquals(DeviceButtons.Known(pad, DeviceButtons.By.USER), Mappings.buttons(context, address))
        assertEquals(listOf("D-pad", "Standard").sorted(), names(address).sorted())
        assertFalse(added in Mappings.addable(context, address))
    }

    @Test
    fun aTouchscreenAloneHasNoButtons() {
        val address = "00:00:00:00:01:0B"
        assertEquals(DeviceButtons.Unheard, Mappings.buttons(context, address))
        Mappings.declared(context, address, intArrayOf(126))
        assertEquals(DeviceButtons.None, Mappings.buttons(context, address))
    }

    @Test
    fun aMappingChosenBeforeModesComesFirst() {
        val address = "00:00:00:00:01:07"
        val prefs = Profiles.prefsOf(context, Profiles.default(context).id)
        prefs.edit().putString("mapping", "cfmoto-1000mtx-dpad").putString("unit", """{"model":"FA85","address":"$address"}""").apply()
        // The default profile's choice goes to devices with none.
        Devices.setEnabled(context, address, "Bike", true)
        assertEquals(listOf("D-pad", "Standard"), names(address))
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
        assertEquals("Standard", mode("maps"))
        Modes.next(context, "maps")
        assertEquals("D-pad", mode("maps"))
        assertEquals("D-pad", HomeOverlay.mode?.name)
        assertEquals("Standard", mode("music"))
        HomeOverlay.mode = null
        // Told only when the mode differs from the last one.
        Modes.entered(context, "maps")
        assertNull(HomeOverlay.mode)
        Modes.entered(context, "music")
        assertEquals("Standard", HomeOverlay.mode?.name)
        Modes.choose(context, "maps", controls.modes[0].id)
        assertEquals("Standard", mode("maps"))
    }
}
