package io.github.cfraz89.slipstream

import android.app.Application
import io.github.cfraz89.slipstream.launcher.Basic
import io.github.cfraz89.slipstream.launcher.BasicHint
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.NavigationOrientations
import io.github.cfraz89.slipstream.launcher.Side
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

    private fun Controls.names() = modes.map { it.title.text(context) }

    private fun names(address: String) = Mappings.controls(context, address).names()

    private fun Controls.says(mode: Mapping, place: PadPlace) =
        labels(mode).getValue(place).let { listOf(it.text) + it.more }.map { it.text(context) }

    private fun Controls.opens(mode: Mapping) = opener(mode)?.let { Triple(it.title.text(context), it.place, it.gesture) }

    private fun Controls.does(mode: Mapping) = PadPlace.entries.map { mode.action(layout.pad.getValue(it)) }

    @Test
    fun theCfmotoStartsAsADpadAndHasItsFactoryMapping() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:01"))
        val (dpad, navigation) = controls.modes
        assertEquals(listOf("D-pad", "Navigation"), controls.names())
        assertEquals(listOf(Action.PREVIOUS, Action.SELECT, Action.NEXT, Action.BACK, Action.DASH), controls.does(navigation))
        assertEquals(listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), controls.does(dpad))
        assertEquals(dpad, controls.after(navigation))
        assertEquals(navigation, controls.after(dpad))
        assertEquals(Triple("Middle", PadPlace.MIDDLE, Gesture.PRESS), controls.opens(navigation))
        assertEquals(Triple("Hold middle", PadPlace.MIDDLE, Gesture.HOLD), controls.opens(dpad))
        assertEquals(setOf(PadPlace.UP, PadPlace.DOWN), controls.moves(navigation))
        assertEquals(PadPlace.entries.toSet() - PadPlace.MIDDLE, controls.moves(dpad))
        assertEquals(listOf(false, true), controls.modes.map(controls::steps))
        assertEquals(listOf("Open/hide dash"), controls.says(navigation, PadPlace.MIDDLE))
        assertEquals(listOf("Select", "Twice: Back", "Hold: Open/hide dash"), controls.says(dpad, PadPlace.MIDDLE))
        assertEquals(listOf("Previous item"), controls.says(navigation, PadPlace.UP))
        assertEquals(listOf("Up"), controls.says(dpad, PadPlace.UP))
    }

    @Test
    fun aMappingsOrientationsAreTheWaysItMoves() {
        val address = cfmoto("00:00:00:00:01:14")
        val (dpad, navigation) = Mappings.controls(context, address).modes
        assertEquals(NavigationOrientations.VERTICAL, navigation.navigationOrientations)
        assertEquals(NavigationOrientations.BOTH, dpad.navigationOrientations)
        assertEquals(
            listOf(NavigationOrientations.BOTH, NavigationOrientations.VERTICAL),
            listOf(Mapping.DPAD, Mapping.NAVIGATION).map { it.navigationOrientations },
        )
        assertEquals(NavigationOrientations.VERTICAL, Mappings.add(context, address, navigation).navigationOrientations)
        val blank = Mappings.add(context, address)
        assertEquals(NavigationOrientations.NONE, blank.navigationOrientations)
        assertEquals(NavigationOrientations.HORIZONTAL, blank.with(Input.BACK, Gesture.PRESS, Action.LEFT).navigationOrientations)
    }

    @Test
    fun onPortraitTheDashsMenusRunTheWayAMappingChangesThem() {
        fun sides(orientations: NavigationOrientations) = Side.entries.map { orientations.side(it, landscape = false) }
        assertEquals(listOf(Side.LEFT, Side.LEFT, Side.RIGHT, Side.LEFT), sides(NavigationOrientations.VERTICAL))
        for (sideways in listOf(NavigationOrientations.HORIZONTAL, NavigationOrientations.BOTH)) {
            assertEquals(listOf(Side.BOTTOM, Side.TOP, Side.BOTTOM, Side.BOTTOM), sides(sideways))
        }
        assertEquals(Side.entries, sides(NavigationOrientations.NONE))
    }

    @Test
    fun onLandscapeTheDashsMenusRunDownTheSideInEveryMode() {
        for (orientations in NavigationOrientations.entries) {
            assertEquals(
                listOf(Side.LEFT, Side.LEFT, Side.RIGHT, Side.LEFT),
                Side.entries.map { orientations.side(it, landscape = true) },
            )
        }
    }

    @Test
    fun theDashsButtonsFollowTheMode() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:02"))
        val (dpad, navigation) = controls.modes.map(controls::dash)
        assertEquals(listOf(Action.UP, Action.SELECT, Action.DOWN, Action.BACK, Action.CLOSE_DASH), controls.does(navigation))
        assertEquals(listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), controls.does(dpad))
        assertEquals(listOf(emptyMap(), mapOf(Input.VOICE to Action.CLOSE_DASH)), listOf(navigation, dpad).map { it.longPress })
        assertEquals(listOf(emptyMap(), mapOf(Input.VOICE to Action.BACK)), listOf(navigation, dpad).map { it.doublePress })
    }

    @Test
    fun theBasicsAreInTheModesButtons() {
        val upDown = BasicHint(Basic.MOVE, setOf(PadPlace.UP, PadPlace.DOWN))
        val pad = Mappings.controls(context, cfmoto("00:00:00:00:01:10"))
        assertEquals(
            listOf(upDown, BasicHint(Basic.SELECT, setOf(PadPlace.MIDDLE)), BasicHint(Basic.MENUS, setOf(PadPlace.LEFT, PadPlace.RIGHT))),
            pad.basics(pad.modes[0]),
        )
        assertEquals(
            listOf(upDown, BasicHint(Basic.SELECT, setOf(PadPlace.RIGHT)), BasicHint(Basic.BACK, setOf(PadPlace.LEFT))),
            pad.basics(pad.modes[1]),
        )
        val address = "00:00:00:00:01:11"
        Mappings.declared(context, address, intArrayOf(23, 19, 20, 79, 6, 87, 88))
        val dial = Mappings.controls(context, address)
        assertEquals(
            listOf(
                BasicHint(Basic.MOVE, setOf(PadPlace.LEFT, PadPlace.RIGHT)), BasicHint(Basic.SELECT, setOf(PadPlace.MIDDLE)),
                BasicHint(Basic.BACK, setOf(PadPlace.MIDDLE), wording(R.string.twice)),
            ),
            dial.basics(dial.modes.single()),
        )
        assertEquals(listOf(false, true, true), (pad.modes.map(pad::layered) + dial.modes.map(dial::layered)))
    }

    @Test
    fun everyPadIsLayeredInNavigation() {
        val address = "00:00:00:00:01:12"
        Mappings.declared(context, address, intArrayOf(19, 20, 21, 22, 23, 4, 3))
        val controls = Mappings.controls(context, address)
        assertEquals(listOf("D-pad", "Navigation"), controls.names())
        assertEquals(listOf(false, true), controls.modes.map(controls::layered))
        val dash = controls.dash(controls.modes[1])
        assertEquals(listOf(Action.UP, Action.SELECT, Action.DOWN, Action.BACK, Action.SELECT), controls.does(dash))
        assertEquals(Action.CLOSE_DASH, dash.action(Input.HOME))
        assertEquals(mapOf(Input.SELECT to Action.CLOSE_DASH), dash.longPress)
    }

    @Test
    fun withABackButtonADialsHomeOnlyOpensAndCloses() {
        val address = "00:00:00:00:01:13"
        Mappings.declared(context, address, intArrayOf(19, 20, 23, 4, 3))
        val controls = Mappings.controls(context, address)
        val mode = controls.modes.single()
        val dash = controls.dash(mode)
        assertEquals(Action.BACK to Action.CLOSE_DASH, dash.action(Input.BACK) to dash.action(Input.HOME))
        assertEquals("Back says so itself", listOf(Basic.MOVE, Basic.SELECT), controls.basics(mode).map { it.basic })
    }

    @Test
    fun withNoOtherWayBackWhatOpensItGoesBack() {
        val address = "00:00:00:00:01:0A"
        Mappings.declared(context, address, intArrayOf(19, 20, 23, 3))
        val controls = Mappings.controls(context, address)
        assertEquals("knob", controls.type.id)
        assertEquals(PadPlace.MIDDLE, controls.opener(controls.modes.first())?.place)
        val dash = controls.dash(controls.modes.first())
        assertEquals(Action.SELECT, dash.action(Input.SELECT))
        assertEquals(Action.BACK, dash.action(Input.HOME))
        assertEquals(mapOf(Input.SELECT to Action.BACK), dash.longPress)
    }

    @Test
    fun pressingADialTwiceOpensTheDashThenGoesBack() {
        val address = "00:00:00:00:01:0C"
        Mappings.declared(context, address, intArrayOf(23, 19, 20, 79, 6, 87, 88))
        val controls = Mappings.controls(context, address)
        val mode = controls.modes.single()
        assertEquals(listOf("Navigation"), controls.names())
        assertEquals(Triple("Press twice", PadPlace.MIDDLE, Gesture.TWICE), controls.opens(mode))
        assertEquals(listOf("Select", "Twice: Open dash/back"), controls.says(mode, PadPlace.MIDDLE))
        val dash = controls.dash(mode)
        assertEquals(Action.SELECT, dash.action(Input.SELECT))
        assertEquals(Action.BACK, dash.doublePress[Input.SELECT])
        assertEquals(Action.UP to Action.DOWN, dash.action(Input.UP) to dash.action(Input.DOWN))
        val held = Mapping.Custom("held", "Held", longPress = mapOf(Input.SELECT to Action.DASH))
        assertEquals(mapOf(Input.SELECT to Action.BACK), controls.dash(held).longPress)
    }

    @Test
    fun trackButtonsSkipTracksUntilMapped() {
        val address = "00:00:00:00:01:0D"
        Mappings.declared(context, address, intArrayOf(23, 19, 20, 87, 88))
        val controls = Mappings.controls(context, address)
        val mode = controls.modes.single()
        assertEquals(listOf(Input.VOICE, Input.PREVIOUS_TRACK, Input.NEXT_TRACK), controls.layout.beside)
        assertEquals(Action.NEXT_TRACK, mode.action(Input.NEXT_TRACK))
        assertEquals(Action.NEXT_TRACK, controls.dash(mode).action(Input.NEXT_TRACK))
        val changed = Mappings.add(context, address, mode).with(Input.NEXT_TRACK, Gesture.PRESS, Action.NONE)
        Mappings.save(context, changed)
        assertEquals(changed, Mappings.controls(context, address).modes.last())
        assertEquals(Action.NONE, changed.action(Input.NEXT_TRACK))
        assertEquals(Action.PREVIOUS_TRACK, changed.action(Input.PREVIOUS_TRACK))
    }

    @Test
    fun aCopyStartsAsTheMappingItsOfAndANewOneWithNothingMapped() {
        val address = cfmoto("00:00:00:00:01:03")
        val navigation = Mappings.controls(context, address).modes[1]
        val copy = Mappings.add(context, address, navigation)
        val blank = Mappings.add(context, address)
        assertEquals(listOf("D-pad", "Navigation", "Navigation copy", "Mapping 1"), names(address))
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
        assertEquals(listOf("Navigation", "D-pad", "Mapping 1"), names(address))
        Mappings.setOrder(context, address, listOf(added) + Mappings.controls(context, address).modes.dropLast(1))
        assertEquals(listOf("Mapping 1", "Navigation", "D-pad"), names(address))
        Mappings.delete(context, added)
        assertEquals(listOf("Navigation", "D-pad"), names(address))
    }

    @Test
    fun customMappingsAreSharedByDevicesWithTheSameSwitchgear() {
        val address = "00:00:00:00:01:06"
        Mappings.declared(context, address, intArrayOf(23, 4, 19, 20, 126))
        val added = Mappings.add(context, address)
        assertEquals("knob", added.type)
        assertEquals(listOf("D-pad", "Navigation"), names(cfmoto("00:00:00:00:01:05")))
        Mappings.chooseType(context, address, SwitchgearType.CfmotoPad)
        assertEquals(DeviceSwitchgear.Known(SwitchgearType.CfmotoPad, DeviceSwitchgear.By.USER), Mappings.switchgear(context, address))
        assertEquals(listOf("D-pad", "Navigation"), names(address))
        Mappings.add(context, address)
        assertEquals(listOf("D-pad", "Navigation", "Mapping 1"), names("00:00:00:00:01:05"))
    }

    @Test
    fun aCustomMappingSendsAnyKeyAndSoundWorksInTheDash() {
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
        assertEquals(Action.VOLUME_UP, controls.dash(mapping).action(Input.NEXT_TRACK))
        assertEquals(Action.PREVIOUS_TRACK, controls.dash(mapping).action(Input.PREVIOUS_TRACK))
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
        chosenBefore(address, "cfmoto-1000mtx-standard")
        assertEquals(listOf("Navigation", "D-pad"), names(address))
    }

    @Test
    fun oneItsTypeLacksIsCopied() {
        val address = "00:00:00:00:01:0F"
        chosenBefore(address, "direct")
        assertEquals(listOf("D-pad copy", "D-pad", "Navigation"), names(address))
        assertEquals(Mapping.DPAD.actions, Mappings.controls(context, address).modes[0].actions)
    }

    @Test
    fun homeSavedInACustomMappingOpensTheDash() {
        assertEquals(Action.DASH, Action.saved("HOME"))
        assertEquals(Action.BACK, Action.saved("BACK"))
        assertNull(Action.saved("NAVBAR"))
    }

    @Test
    fun eachAppKeepsItsModeAndNewOnesGetTheFirst() {
        val address = cfmoto("00:00:00:00:01:08")
        val controls = Mappings.controls(context, address)
        fun mode(app: String?) = Modes.current(context, controls, app).title.text(context)
        fun shown() = HomeDash.mode?.name?.text(context)
        assertEquals("D-pad", mode("maps"))
        Modes.next(context, "maps")
        assertEquals("Navigation", mode("maps"))
        assertEquals("Navigation", shown())
        assertEquals("D-pad", mode("music"))
        HomeDash.mode = null
        HomeDash.byTouch = true
        Modes.entered(context, "maps")
        assertNull(HomeDash.mode)
        HomeDash.byTouch = false
        // Named each time while new, then only when it differs from the last one.
        repeat(3) {
            HomeDash.mode = null
            Modes.entered(context, "maps")
            assertEquals("Navigation", shown())
            assertEquals(true, HomeDash.pad?.isNew)
            Modes.used(context, "maps")
        }
        assertEquals(false, HomeDash.pad?.isNew)
        HomeDash.mode = null
        Modes.entered(context, "maps")
        assertNull(HomeDash.mode)
        Modes.entered(context, "music")
        assertEquals("D-pad", shown())
        Modes.choose(context, "maps", controls.modes[0].id)
        assertEquals("D-pad", mode("maps"))
    }

    @Test
    fun anAppsModeIsItsDevicesAlone() {
        fun mode(address: String): String {
            cfmoto(address)
            return Modes.current(context, Mappings.active(context), "maps").title.text(context)
        }
        val (one, other) = listOf("00:00:00:00:01:12", "00:00:00:00:01:13")
        mode(one)
        Modes.next(context, "maps")
        assertEquals(listOf("Navigation", "D-pad", "Navigation"), listOf(one, other, one).map(::mode))
    }
}
