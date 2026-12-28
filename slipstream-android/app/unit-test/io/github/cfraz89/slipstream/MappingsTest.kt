package io.github.cfraz89.slipstream

import android.app.Application
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.HomeOverlay
import io.github.cfraz89.slipstream.launcher.OverlayKey
import io.github.cfraz89.slipstream.launcher.PadPress
import org.junit.Assert.assertEquals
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

    private fun Controls.does(mode: Mapping) = PadPlace.entries.map { mode.action(layout.pad.getValue(it)) }

    @Test
    fun theCfmotoStartsWithItsFactoryMappingAndHasADpad() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:01"))
        val (navigation, dpad) = controls.modes
        assertEquals(listOf("Navigation", "D-pad"), controls.modes.map { it.name })
        assertEquals(listOf(Action.PREVIOUS, Action.SELECT, Action.NEXT, Action.BACK, Action.OVERLAY), controls.does(navigation))
        assertEquals(listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), controls.does(dpad))
        assertEquals(dpad, controls.after(navigation))
        assertEquals(navigation, controls.after(dpad))
        assertEquals(PadPress("Middle", PadPlace.MIDDLE), controls.opener(navigation))
        assertEquals(PadPress("Hold middle", PadPlace.MIDDLE, Gesture.HOLD), controls.opener(dpad))
        assertEquals(setOf(PadPlace.UP, PadPlace.DOWN), controls.moves(navigation))
        assertEquals(PadPlace.entries.toSet() - PadPlace.MIDDLE, controls.moves(dpad))
        assertEquals(PadLabel("Select", listOf("Hold: Overlay")), controls.labels(dpad)[PadPlace.MIDDLE])
    }

    @Test
    fun theOverlaysButtonsFollowTheMode() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:02"))
        val (navigation, dpad) = controls.modes.map(controls::overlay)
        assertEquals(listOf(Action.UP, Action.SELECT, Action.DOWN, Action.BACK, Action.OVERLAY), controls.does(navigation))
        assertEquals(emptyMap<Input, Action>(), navigation.longPress)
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
        assertEquals("knob", controls.type.id)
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
        assertEquals("Navigation", mode.name)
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
        assertEquals(listOf(Input.VOICE, Input.PREVIOUS_TRACK, Input.NEXT_TRACK), controls.layout.beside)
        assertEquals(Action.NEXT_TRACK, mode.action(Input.NEXT_TRACK))
        assertEquals(Action.NEXT_TRACK, controls.overlay(mode).action(Input.NEXT_TRACK))
        val changed = Mappings.add(context, address, mode).with(Input.NEXT_TRACK, Gesture.PRESS, Action.NONE)
        Mappings.save(context, changed)
        assertEquals(changed, Mappings.controls(context, address).modes.last())
        assertEquals(Action.NONE, changed.action(Input.NEXT_TRACK))
        assertEquals(Action.PREVIOUS_TRACK, changed.action(Input.PREVIOUS_TRACK))
    }

    @Test
    fun aCopyStartsAsTheMappingItsOfAndANewOneWithNothingMapped() {
        val address = cfmoto("00:00:00:00:01:03")
        val navigation = Mappings.controls(context, address).modes[0]
        val copy = Mappings.add(context, address, navigation)
        val blank = Mappings.add(context, address)
        assertEquals(listOf("Navigation", "D-pad", "Navigation copy", "Mapping 1"), names(address))
        assertEquals(navigation.actions, copy.actions)
        val controls = Mappings.controls(context, address)
        assertEquals(List(5) { Action.NONE }, controls.does(blank))
        assertNull(controls.opener(blank))
        Mappings.add(context, address, navigation)
        assertEquals("Navigation copy 2", names(address).last())
    }

    @Test
    fun mappingsKeepTheirOrderWithNewOnesLast() {
        val address = cfmoto("00:00:00:00:01:04")
        Mappings.setOrder(context, address, Mappings.controls(context, address).modes.reversed())
        val added = Mappings.add(context, address)
        assertEquals(listOf("D-pad", "Navigation", "Mapping 1"), names(address))
        Mappings.setOrder(context, address, listOf(added) + Mappings.controls(context, address).modes.dropLast(1))
        assertEquals(listOf("Mapping 1", "D-pad", "Navigation"), names(address))
        Mappings.delete(context, added)
        assertEquals(listOf("D-pad", "Navigation"), names(address))
    }

    @Test
    fun customMappingsAreSharedByDevicesWithTheSameSwitchgear() {
        val address = "00:00:00:00:01:06"
        Mappings.declared(context, address, intArrayOf(23, 4, 19, 20, 126))
        val added = Mappings.add(context, address)
        assertEquals("knob", added.type)
        assertEquals(listOf("Navigation", "D-pad"), names(cfmoto("00:00:00:00:01:05")))
        Mappings.chooseType(context, address, SwitchgearType.CfmotoPad)
        assertEquals(DeviceSwitchgear.Known(SwitchgearType.CfmotoPad, DeviceSwitchgear.By.USER), Mappings.switchgear(context, address))
        assertEquals(listOf("Navigation", "D-pad"), names(address))
        Mappings.add(context, address)
        assertEquals(listOf("Navigation", "D-pad", "Mapping 1"), names("00:00:00:00:01:05"))
    }

    @Test
    fun aCustomMappingSendsAnyKeyAndSoundWorksInTheOverlay() {
        val address = "00:00:00:00:01:0E"
        Mappings.declared(context, address, intArrayOf(23, 19, 20, 21, 22, 87, 88))
        val mapping = Mappings.add(context, address)
            .with(Input.UP, Gesture.HOLD, Action.F5)
            .with(Input.NEXT_TRACK, Gesture.PRESS, Action.VOLUME_UP)
            .with(Input.PREVIOUS_TRACK, Gesture.PRESS, Action.PAGE_UP)
        Mappings.save(context, mapping)
        val controls = Mappings.controls(context, address)
        assertEquals(mapping, controls.modes.last())
        assertEquals(Action.F5, mapping.action(Input.UP, Gesture.HOLD))
        assertEquals(Action.VOLUME_UP, controls.overlay(mapping).action(Input.NEXT_TRACK))
        assertEquals(Action.PREVIOUS_TRACK, controls.overlay(mapping).action(Input.PREVIOUS_TRACK))
    }

    @Test
    fun aTouchscreenAloneHasNoButtons() {
        val address = "00:00:00:00:01:0B"
        assertEquals(DeviceSwitchgear.Unheard, Mappings.switchgear(context, address))
        Mappings.declared(context, address, intArrayOf(126))
        assertEquals(DeviceSwitchgear.None, Mappings.switchgear(context, address))
    }

    private fun chosenBefore(address: String, id: String) {
        val prefs = Profiles.prefsOf(context, Profiles.default(context).id)
        prefs.edit().putString("mapping", id).putString("unit", """{"model":"FA85","address":"$address"}""").apply()
        // The default profile's choice goes to devices with none.
        Devices.setEnabled(context, address, "Bike", true)
    }

    @Test
    fun aMappingChosenBeforeModesComesFirst() {
        val address = "00:00:00:00:01:07"
        chosenBefore(address, "cfmoto-1000mtx-dpad")
        assertEquals(listOf("D-pad", "Navigation"), names(address))
    }

    @Test
    fun oneItsTypeLacksIsCopied() {
        val address = "00:00:00:00:01:0F"
        chosenBefore(address, "direct")
        assertEquals(listOf("D-pad copy", "Navigation", "D-pad"), names(address))
        assertEquals(Mapping.DPAD.actions, Mappings.controls(context, address).modes[0].actions)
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
        assertEquals("Navigation", mode("maps"))
        Modes.next(context, "maps")
        assertEquals("D-pad", mode("maps"))
        assertEquals("D-pad", HomeOverlay.mode?.name)
        assertEquals("Navigation", mode("music"))
        HomeOverlay.mode = null
        // Told only when the mode differs from the last one.
        Modes.entered(context, "maps")
        assertNull(HomeOverlay.mode)
        Modes.entered(context, "music")
        assertEquals("Navigation", HomeOverlay.mode?.name)
        Modes.choose(context, "maps", controls.modes[0].id)
        assertEquals("Navigation", mode("maps"))
    }
}
