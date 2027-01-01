package io.github.cfraz89.slipstream

import android.app.Application
import io.github.cfraz89.slipstream.launcher.Basic
import io.github.cfraz89.slipstream.launcher.BasicHint
import io.github.cfraz89.slipstream.launcher.DashApp
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.NavigationOrientations
import io.github.cfraz89.slipstream.launcher.Side
import io.github.cfraz89.slipstream.ui.R as UiR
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

    private val blank = Mapping.BuiltIn("blank", R.string.action_nothing, Input.entries.associateWith { Action.NONE })

    private fun Controls.names() = listed.map { title(it).text(context) }

    /** The default first. */
    private fun names(address: String) = Mappings.controls(context, address).modes.map { it.title.text(context) }

    private fun Controls.says(mode: Mapping, place: PadPlace) =
        labels(mode).getValue(place).let { listOf(it.text) + it.more }.map { it.text(context) }

    private fun Controls.opens() = opener?.let { Triple(it.title.text(context), it.place, it.gesture) }

    private fun Controls.does(mode: Mapping) = PadPlace.entries.map { mode.action(layout.pad.getValue(it)) }

    @Test
    fun theCfmotoStartsAsADpadAndHasItsFactoryMapping() {
        val controls = Mappings.controls(context, cfmoto("00:00:00:00:01:01"))
        val (dpad, navigation) = controls.modes
        assertEquals(listOf("D-pad", "Navigation"), controls.names())
        assertEquals(listOf(Action.PREVIOUS, Action.SELECT, Action.NEXT, Action.BACK, Action.SELECT), controls.does(navigation))
        assertEquals(listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), controls.does(dpad))
        assertEquals(dpad, controls.after(navigation))
        assertEquals(navigation, controls.after(dpad))
        assertEquals(Triple("Hold middle", PadPlace.MIDDLE, Gesture.HOLD), controls.opens())
        assertEquals(listOf(UiR.drawable.ic_sl_mode_dpad, UiR.drawable.ic_sl_mode_navigation), controls.modes.map(controls::icon))
        assertEquals(listOf("Select", "Hold: Open/hide dash"), controls.says(navigation, PadPlace.MIDDLE))
        assertEquals(listOf("Select", "Double: Back", "Hold: Open/hide dash"), controls.says(dpad, PadPlace.MIDDLE))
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
        val blank = Mappings.add(context, address, blank)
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

    /** With Navigation the default. */
    private fun navigating(address: String): Controls {
        Mappings.setOrder(context, address, Mappings.controls(context, address).modes.reversed())
        return Mappings.controls(context, address)
    }

    @Test
    fun theDashsButtonsFollowTheDefaultMappingInEveryApp() {
        val address = cfmoto("00:00:00:00:01:02")
        val dpad = Mappings.controls(context, address)
        assertEquals(listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), dpad.does(dpad.dash))
        assertEquals(mapOf(Input.VOICE to Action.BACK), dpad.dash.doublePress)
        Modes.choose(context, "maps", dpad.modes[1].id)
        assertEquals(dpad.modes[1], Modes.current(context, dpad, "maps"))
        assertEquals("the app's mapping reached the dash", false, HomeDash.pad?.layered)
        val navigation = navigating(address)
        assertEquals(listOf(Action.UP, Action.SELECT, Action.DOWN, Action.BACK, Action.SELECT), navigation.does(navigation.dash))
        assertEquals(emptyMap<Input, Action>(), navigation.dash.doublePress)
        for (controls in listOf(dpad, navigation)) assertEquals(mapOf(Input.VOICE to Action.CLOSE_DASH), controls.dash.longPress)
    }

    @Test
    fun whatOpensTheDashIsTheDevicesAndNoMappingCanUseIt() {
        val (address, other) = cfmoto("00:00:00:00:01:15") to cfmoto("00:00:00:00:01:16")
        val custom = Mappings.add(context, address, Mappings.controls(context, address).default)
            .with(Input.VOICE, Gesture.HOLD, Action.PLAY_PAUSE)
        Mappings.save(context, custom)
        fun controls() = Mappings.controls(context, address)
        fun mine() = controls().mode(custom.id)
        for (press in controls().type.dashChoices) {
            Mappings.setDashPress(context, address, press)
            assertEquals(press, controls().dashPress)
            for (mode in controls().modes) {
                val opens = Input.entries.flatMap { input -> Gesture.entries.map { ButtonPress(input, it) } }.filter { mode.action(it) == Action.DASH }
                assertEquals("${mode.title.text(context)} with $press", setOf(press), opens.filter { it.input != Input.HOME }.toSet())
            }
        }
        val (once, twice, hold) = Gesture.entries.map { ButtonPress(Input.VOICE, it) }
        Mappings.setDashPress(context, address, twice)
        assertEquals("a built-in's Back moves", Action.BACK, controls().default.action(hold))
        assertEquals(Action.PLAY_PAUSE, mine().action(hold))
        Mappings.setDashPress(context, address, once)
        assertEquals(Action.SELECT, controls().default.action(hold))
        assertEquals("right selects in the dash", Action.SELECT, controls().dash.action(Input.SELECT))
        Mappings.setDashPress(context, address, hold)
        assertEquals("what it hid comes back", Action.BACK, mine().action(twice))
        Mappings.use(context, address, "maps", custom.id)
        Mappings.change(context, address, "maps", ButtonPress(Input.UP, Gesture.PRESS), Action.F5)
        Mappings.setDashPress(context, address, once)
        val controls = controls()
        assertEquals("changing a button loses it", Action.PLAY_PAUSE, Mappings.used(context, address, controls, "maps").action(hold))
        assertEquals("the one it came from changed", Action.UP, mine().action(Input.UP))
        assertEquals("another device's changed", hold, Mappings.controls(context, other).dashPress)
    }

    private val up = ButtonPress(Input.UP, Gesture.PRESS)

    @Test
    fun changingAButtonGivesThatAppCustomButtons() {
        val address = cfmoto("00:00:00:00:01:18")
        fun controls() = Mappings.controls(context, address)
        fun used(app: String?) = Mappings.used(context, address, controls(), app)
        fun styles(app: String?) = controls().within(app).names()
        val (dpad, navigation) = controls().modes
        Mappings.use(context, address, "maps", dpad.id)
        assertEquals("one given the default by name", setOf("maps"), Mappings.apps(context, address))
        Mappings.change(context, address, "maps", up, Action.VOLUME_UP)
        Mappings.change(context, address, "maps", ButtonPress(Input.VOICE, Gesture.TWICE), Action.MUTE)
        assertEquals(listOf(Action.VOLUME_UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), controls().does(used("maps")))
        assertEquals(Action.MUTE, used("maps").doublePress[Input.VOICE])
        assertEquals(UiR.drawable.ic_sl_mode_custom, controls().icon(used("maps")))
        assertEquals(listOf(dpad, dpad), listOf(used(null), used("music")))
        assertEquals(listOf("D-pad", "Navigation", "Custom"), styles("maps"))
        for (app in listOf("music", null)) assertEquals(listOf("D-pad", "Navigation"), styles(app))

        Mappings.use(context, address, "maps", navigation.id)
        assertEquals("it lost its custom ones", listOf("D-pad", "Navigation", "Custom"), styles("maps"))
        Mappings.change(context, address, "maps", up, Action.F5)
        assertEquals(listOf(Action.F5, Action.SELECT, Action.NEXT, Action.BACK, Action.SELECT), controls().does(used("maps")))
        assertEquals(listOf("D-pad", "Navigation", "Custom"), styles("maps"))

        Mappings.remove(context, address, "maps")
        assertEquals(dpad, used("maps"))
        assertEquals(listOf("D-pad", "Navigation"), names(address))
        assertEquals(emptySet<String>(), Mappings.apps(context, address))
    }

    @Test
    fun deletingACustomSchemeGoesBackToTheDefault() {
        val address = cfmoto("00:00:00:00:01:1B")
        fun controls() = Mappings.controls(context, address)
        fun used(app: String?) = Mappings.used(context, address, controls(), app)
        val (dpad, navigation) = controls().modes
        Mappings.use(context, address, null, navigation.id)
        for (app in listOf(null, "maps")) Mappings.change(context, address, app, up, Action.VOLUME_UP)
        Mappings.use(context, address, "music", controls().default.id)

        Mappings.delete(context, controls().own(null)!!)
        assertEquals("not its type's first", listOf(dpad, dpad), listOf(null, "music").map { used(it) })
        assertEquals("an app lost its own", Action.VOLUME_UP, used("maps").action(up))
        Mappings.use(context, address, null, navigation.id)
        Mappings.delete(context, controls().own("maps")!!)
        assertEquals("the default changed with an app's", listOf(navigation, navigation), listOf(null, "maps").map { used(it) })
        assertEquals(setOf("maps", "music"), Mappings.apps(context, address))
        assertEquals(setOf("D-pad", "Navigation"), names(address).toSet())
    }

    @Test
    fun theDefaultsCustomButtonsReachAppsWithoutTheirOwn() {
        val address = cfmoto("00:00:00:00:01:19")
        fun controls() = Mappings.controls(context, address)
        fun used(app: String?) = Mappings.used(context, address, controls(), app)
        Mappings.use(context, address, "maps", controls().modes[1].id)
        Mappings.change(context, address, null, up, Action.VOLUME_UP)
        assertEquals(listOf(Action.VOLUME_UP, Action.PREVIOUS, Action.VOLUME_UP), listOf(null, "maps", "music").map { used(it).action(up) })
        assertEquals(listOf("D-pad", "Navigation", "Custom"), controls().within("maps").names())
        Mappings.change(context, address, "other", up, Action.MUTE)
        assertEquals(listOf("D-pad", "Navigation", "Default - Custom", "Custom"), controls().within("other").names())
        Mappings.remove(context, address, "other")
        Modes.choose(context, "maps", controls().default.id)
        assertEquals(Action.VOLUME_UP, used("maps").action(up))
        assertEquals("another device's", listOf("D-pad", "Navigation"), names(cfmoto("00:00:00:00:01:1A")))

        Mappings.use(context, address, null, controls().modes[1].id)
        assertEquals("an app can use what only the default could", listOf("D-pad", "Navigation"), controls().within("maps").names())
        Mappings.forget(context, address)
        assertEquals(listOf("D-pad", "Navigation"), names(cfmoto(address)))
    }

    @Test
    fun whatTheDashNeedsCantOpenIt() {
        fun choices(type: SwitchgearType) = type.dashChoices.map { it.input to it.gesture }
        assertEquals(Gesture.entries.map { Input.VOICE to it }, choices(SwitchgearType.CfmotoPad))
        val dial = SwitchgearType.Dial(setOf(Input.UP, Input.DOWN, Input.SELECT, Input.HOME))
        assertEquals(listOf(Input.SELECT to Gesture.TWICE, Input.SELECT to Gesture.HOLD), choices(dial))
        val chosen = ButtonPress(Input.SELECT, Gesture.PRESS)
        assertEquals("one its type lacks", dial.dashDefault, Controls(dial, dial.mappings, chosen).dashPress)
    }

    @Test
    fun theBasicsAreInTheDashsButtons() {
        val upDown = BasicHint(Basic.MOVE, setOf(PadPlace.UP, PadPlace.DOWN))
        val cfmoto = cfmoto("00:00:00:00:01:10")
        val pad = Mappings.controls(context, cfmoto)
        assertEquals(
            listOf(
                upDown, BasicHint(Basic.SELECT, setOf(PadPlace.MIDDLE)),
                BasicHint(Basic.BACK, setOf(PadPlace.MIDDLE), wording(R.string.times_two)),
                BasicHint(Basic.MENUS, setOf(PadPlace.LEFT, PadPlace.RIGHT)),
            ),
            pad.basics(),
        )
        val navigation = navigating(cfmoto)
        assertEquals(listOf(Basic.MOVE, Basic.SELECT, Basic.BACK), navigation.basics().map { it.basic })
        assertEquals(BasicHint(Basic.BACK, setOf(PadPlace.LEFT)), navigation.basics().last())
        val address = "00:00:00:00:01:11"
        Mappings.declared(context, address, intArrayOf(23, 19, 20, 79, 6, 87, 88))
        val dial = Mappings.controls(context, address)
        assertEquals(
            listOf(
                BasicHint(Basic.MOVE, setOf(PadPlace.LEFT, PadPlace.RIGHT)), BasicHint(Basic.SELECT, setOf(PadPlace.MIDDLE)),
                BasicHint(Basic.BACK, setOf(PadPlace.MIDDLE), wording(R.string.times_two)),
            ),
            dial.basics(),
        )
        assertEquals(listOf(false, true, true), listOf(pad, navigation, dial).map { it.layered })
    }

    @Test
    fun everyPadIsLayeredInNavigation() {
        val address = "00:00:00:00:01:12"
        Mappings.declared(context, address, intArrayOf(19, 20, 21, 22, 23, 4, 3))
        assertEquals(listOf("D-pad", "Navigation"), names(address))
        assertEquals(false, Mappings.controls(context, address).layered)
        val controls = navigating(address)
        assertEquals(true, controls.layered)
        val dash = controls.dash
        assertEquals(listOf(Action.UP, Action.SELECT, Action.DOWN, Action.BACK, Action.SELECT), controls.does(dash))
        assertEquals(Action.CLOSE_DASH, dash.action(Input.HOME))
        assertEquals(mapOf(Input.SELECT to Action.CLOSE_DASH), dash.longPress)
    }

    @Test
    fun leftGoesToTheMenusAndRightIntoOneWhenUpAndDownStep() {
        val type = SwitchgearType.CfmotoPad
        val stepping = Mapping.Custom("mine", "Mine", type.mappings.first().actions + mapOf(Input.UP to Action.PREVIOUS, Input.DOWN to Action.NEXT))
        val controls = Controls(type, listOf(stepping))
        fun inDash(place: PadPlace) = controls.dash.action(type.layout.pad.getValue(place))
        assertEquals(true, controls.layered)
        assertEquals(listOf(Action.BACK, Action.SELECT, Action.SELECT), listOf(PadPlace.LEFT, PadPlace.RIGHT, PadPlace.MIDDLE).map(::inDash))
        assertEquals(
            listOf(
                BasicHint(Basic.MOVE, setOf(PadPlace.UP, PadPlace.DOWN)), BasicHint(Basic.SELECT, setOf(PadPlace.RIGHT, PadPlace.MIDDLE)),
                BasicHint(Basic.MENU, setOf(PadPlace.LEFT)),
            ),
            controls.basics(),
        )
    }

    @Test
    fun besideSideMenusEveryPadGoesBackToThemAndIn() {
        val pad = Mappings.controls(context, cfmoto("00:00:00:00:01:1B"))
        val beside = pad.copy(sideMenus = true)
        assertEquals(listOf(false, true), listOf(pad, beside).map { it.layered })
        assertEquals(listOf(Action.UP, Action.SELECT, Action.DOWN, Action.BACK, Action.SELECT), beside.does(beside.dash))
        assertEquals(listOf(Basic.MOVE, Basic.SELECT, Basic.MENU), beside.basics().map { it.basic })
        assertEquals("its tabs lost their labels", NavigationOrientations.BOTH, beside.navigationOrientations)
    }

    @Test
    fun theDashsMenusAreAtTheSideOfALandscapeDisplay() {
        cfmoto("00:00:00:00:01:1C")
        try {
            for (landscape in listOf(true, false)) {
                HomeDash.landscape = landscape
                assertEquals(landscape, Mappings.active(context).layered)
            }
        } finally {
            HomeDash.landscape = false
        }
    }

    @Test
    fun withABackButtonADialsHomeOnlyOpensAndCloses() {
        val address = "00:00:00:00:01:13"
        Mappings.declared(context, address, intArrayOf(19, 20, 23, 4, 3))
        val controls = Mappings.controls(context, address)
        val dash = controls.dash
        assertEquals(Action.BACK to Action.CLOSE_DASH, dash.action(Input.BACK) to dash.action(Input.HOME))
        assertEquals("Back says so itself", listOf(Basic.MOVE, Basic.SELECT), controls.basics().map { it.basic })
    }

    @Test
    fun withNoOtherWayBackWhatOpensItGoesBack() {
        val address = "00:00:00:00:01:0A"
        Mappings.declared(context, address, intArrayOf(19, 20, 23, 3))
        val controls = Mappings.controls(context, address)
        assertEquals("knob", controls.type.id)
        assertEquals(PadPlace.MIDDLE, controls.opener?.place)
        val dash = controls.dash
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
        assertEquals(Triple("Double press",PadPlace.MIDDLE, Gesture.TWICE), controls.opens())
        assertEquals(listOf("Select", "Double: Open dash/back"), controls.says(mode, PadPlace.MIDDLE))
        val dash = controls.dash
        assertEquals(Action.SELECT, dash.action(Input.SELECT))
        assertEquals(Action.BACK, dash.doublePress[Input.SELECT])
        assertEquals(Action.UP to Action.DOWN, dash.action(Input.UP) to dash.action(Input.DOWN))
        Mappings.setDashPress(context, address, ButtonPress(Input.SELECT, Gesture.HOLD))
        assertEquals(mapOf(Input.SELECT to Action.BACK), Mappings.controls(context, address).dash.longPress)
    }

    @Test
    fun trackButtonsSkipTracksUntilMapped() {
        val address = "00:00:00:00:01:0D"
        Mappings.declared(context, address, intArrayOf(23, 19, 20, 87, 88))
        val controls = Mappings.controls(context, address)
        val mode = controls.modes.single()
        assertEquals(listOf(Input.VOICE, Input.PREVIOUS_TRACK, Input.NEXT_TRACK), controls.layout.beside)
        assertEquals(Action.NEXT_TRACK, mode.action(Input.NEXT_TRACK))
        assertEquals(Action.NEXT_TRACK, controls.dash.action(Input.NEXT_TRACK))
        Mappings.save(context, Mappings.add(context, address, mode).with(Input.NEXT_TRACK, Gesture.PRESS, Action.NONE))
        val changed = Mappings.controls(context, address).modes.last()
        assertEquals(Action.NONE, changed.action(Input.NEXT_TRACK))
        assertEquals(Action.PREVIOUS_TRACK, changed.action(Input.PREVIOUS_TRACK))
    }

    @Test
    fun aCopyStartsAsTheMappingItsOf() {
        val address = cfmoto("00:00:00:00:01:03")
        val navigation = Mappings.controls(context, address).modes[1]
        val copy = Mappings.add(context, address, navigation)
        val blank = Mappings.add(context, address, blank)
        assertEquals(listOf("D-pad", "Navigation", "Navigation copy", "Nothing copy"), names(address))
        assertEquals(navigation.actions, copy.actions)
        val controls = Mappings.controls(context, address)
        assertEquals(List(5) { Action.NONE }, controls.does(blank))
        assertEquals("a blank one opens the dash too", Action.DASH, controls.mode(blank.id).action(Input.VOICE, Gesture.HOLD))
        Mappings.add(context, address, navigation)
        assertEquals("Navigation copy 2", names(address).last())
    }

    @Test
    fun mappingsKeepTheirOrderWithNewOnesLast() {
        val address = cfmoto("00:00:00:00:01:04")
        Mappings.setOrder(context, address, Mappings.controls(context, address).modes.reversed())
        val added = Mappings.add(context, address, blank)
        assertEquals(listOf("Navigation", "D-pad", "Nothing copy"), names(address))
        Mappings.setOrder(context, address, listOf(added) + Mappings.controls(context, address).modes.dropLast(1))
        assertEquals(listOf("Nothing copy", "Navigation", "D-pad"), names(address))
        Mappings.delete(context, added)
        assertEquals(listOf("D-pad", "Navigation"), names(address))
    }

    @Test
    fun namedMappingsAreSharedByDevicesWithTheSameSwitchgear() {
        val address = "00:00:00:00:01:06"
        Mappings.declared(context, address, intArrayOf(23, 4, 19, 20, 126))
        val added = Mappings.add(context, address, blank)
        assertEquals("knob", added.type)
        assertEquals(listOf("D-pad", "Navigation"), names(cfmoto("00:00:00:00:01:05")))
        Mappings.chooseType(context, address, SwitchgearType.CfmotoPad)
        assertEquals(DeviceSwitchgear.Known(SwitchgearType.CfmotoPad, DeviceSwitchgear.By.USER), Mappings.switchgear(context, address))
        assertEquals(listOf("D-pad", "Navigation"), names(address))
        Mappings.add(context, address, blank)
        assertEquals(listOf("D-pad", "Navigation", "Nothing copy"), names("00:00:00:00:01:05"))
    }

    @Test
    fun aCustomMappingSendsAnyKeyAndSoundWorksInTheDash() {
        val address = "00:00:00:00:01:0E"
        Mappings.declared(context, address, intArrayOf(23, 19, 20, 21, 22, 87, 88))
        val mapping = Mappings.add(context, address, blank)
            .with(Input.UP, Gesture.HOLD, Action.F5)
            .with(Input.NEXT_TRACK, Gesture.PRESS, Action.VOLUME_UP)
            .with(Input.PREVIOUS_TRACK, Gesture.PRESS, Action.PAGE_UP)
        Mappings.save(context, mapping)
        Mappings.setOrder(context, address, listOf(mapping))
        val controls = Mappings.controls(context, address)
        assertEquals(mapping, controls.mappings.first())
        assertEquals(Action.F5, controls.default.action(Input.UP, Gesture.HOLD))
        assertEquals(Action.VOLUME_UP, controls.dash.action(Input.NEXT_TRACK))
        assertEquals(Action.PREVIOUS_TRACK, controls.dash.action(Input.PREVIOUS_TRACK))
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
        assertEquals("listed in the type's order", listOf("D-pad", "Navigation"), Mappings.controls(context, address).names())
    }

    @Test
    fun oneItsTypeLacksIsCopied() {
        val address = "00:00:00:00:01:0F"
        chosenBefore(address, "direct")
        assertEquals(listOf("D-pad copy", "D-pad", "Navigation"), names(address))
        assertEquals(Mapping.DPAD.actions, Mappings.controls(context, address).mappings[0].actions)
    }

    @Test
    fun homeSavedInACustomMappingBecomesWhatOpensTheDash() {
        assertEquals(Action.DASH, Action.saved("HOME"))
        assertEquals(Action.BACK, Action.saved("BACK"))
        assertNull(Action.saved("NAVBAR"))
        val address = "00:00:00:00:01:17"
        Profiles.global(context).edit()
            .putString("profiles_custom", """[{"id":"mine","name":"Mine","actions":{"VOICE":"SELECT"},"double":{"VOICE":"HOME"}}]""").apply()
        chosenBefore(address, "mine")
        val controls = Mappings.controls(context, address)
        assertEquals("mine", controls.default.id)
        assertEquals(ButtonPress(Input.VOICE, Gesture.TWICE), controls.dashPress)
    }

    @Test
    fun eachAppKeepsItsModeAndNewOnesGetTheDefault() {
        val address = cfmoto("00:00:00:00:01:08")
        val controls = Mappings.controls(context, address)
        fun mode(app: String?) = Modes.current(context, controls, app).title.text(context)
        fun shown() = HomeDash.named?.mode?.name?.text(context)
        assertEquals("D-pad", mode("maps"))
        HomeDash.apps = listOf(DashApp("maps", "Maps", null, current = true))
        Modes.next(context, "maps")
        assertEquals("Maps", HomeDash.named?.app)
        HomeDash.apps = emptyList()
        assertEquals("Navigation", mode("maps"))
        assertEquals("Navigation", shown())
        assertEquals("D-pad", mode("music"))
        assertEquals("D-pad", mode(null))
        HomeDash.named = null
        HomeDash.byTouch = true
        Modes.entered(context, "maps")
        assertNull(HomeDash.named)
        HomeDash.byTouch = false
        // Named each time while new, then only when it differs from the last one.
        repeat(3) {
            HomeDash.named = null
            Modes.entered(context, "maps")
            assertEquals("Navigation", shown())
            assertEquals(true, HomeDash.pad?.isNew)
            Modes.used(context, "maps")
        }
        assertEquals(false, HomeDash.pad?.isNew)
        HomeDash.named = null
        Modes.entered(context, "maps")
        assertNull(HomeDash.named)
        Modes.entered(context, "music")
        assertNull("it's on the default", HomeDash.named)
        Modes.entered(context, "maps")
        assertEquals("Navigation", shown())
        Modes.choose(context, "maps", controls.modes[0].id)
        assertEquals("D-pad", mode("maps"))
    }

    @Test
    fun changingTheDefaultLeavesAppsModesAndNamesNone() {
        val address = cfmoto("00:00:00:00:01:14")
        fun inUse(app: String): String? {
            Modes.changed(context, app)
            return HomeDash.pad?.inUse?.text(context)
        }
        val (dpad, navigation) = Mappings.controls(context, address).modes
        Mappings.use(context, address, "music", dpad.id)
        assertEquals("Default - D-pad", inUse("maps"))
        HomeDash.named = null
        Mappings.use(context, address, null, navigation.id)
        assertEquals("D-pad", inUse("music"))
        assertEquals("Default - Navigation", inUse("maps"))
        assertNull(HomeDash.named)
        assertEquals(AppOverride.NONE, AppOverrides.of(context, address, "maps"))
        Mappings.change(context, address, null, ButtonPress(Input.VOICE, Gesture.PRESS), Action.MUTE)
        assertEquals("Default - Custom", inUse("maps"))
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
