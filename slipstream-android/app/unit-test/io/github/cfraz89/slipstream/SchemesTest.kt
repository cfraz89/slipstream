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
class SchemesTest {
    private val context get() = RuntimeEnvironment.getApplication()

    /** Each test's devices are its alone, as [Schemes] outlives them. */
    private fun cfmoto(address: String): String {
        Schemes.identified(context, DeviceIdentity(null, null, "FA85", null, address = address))
        return address
    }

    private val blank = Scheme.BuiltIn("blank", R.string.action_nothing, Input.entries.associateWith { Action.NONE })

    private fun Controls.names() = listed.map { title(it).text(context) }

    /** The default first. */
    private fun names(address: String) = Schemes.controls(context, address).modes.map { it.title.text(context) }

    private fun Controls.says(mode: Scheme, place: PadPlace) =
        labels(mode).getValue(place).let { listOf(it.text) + it.more }.map { it.text(context) }

    private fun Controls.opens() = opener?.let { Triple(it.title.text(context), it.place, it.gesture) }

    private fun Controls.does(mode: Scheme) = PadPlace.entries.map { mode.action(layout.pad.getValue(it)) }

    @Test
    fun theCfmotoStartsAsADpadAndHasItsFactoryScheme() {
        val controls = Schemes.controls(context, cfmoto("00:00:00:00:01:01"))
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
    fun aSchemesOrientationsAreTheWaysItMoves() {
        val address = cfmoto("00:00:00:00:01:14")
        val (dpad, navigation) = Schemes.controls(context, address).modes
        assertEquals(NavigationOrientations.VERTICAL, navigation.navigationOrientations)
        assertEquals(NavigationOrientations.BOTH, dpad.navigationOrientations)
        assertEquals(
            listOf(NavigationOrientations.BOTH, NavigationOrientations.VERTICAL),
            listOf(Scheme.DPAD, Scheme.NAVIGATION).map { it.navigationOrientations },
        )
        assertEquals(NavigationOrientations.VERTICAL, Schemes.add(context, address, navigation).navigationOrientations)
        val blank = Schemes.add(context, address, blank)
        assertEquals(NavigationOrientations.NONE, blank.navigationOrientations)
        assertEquals(NavigationOrientations.HORIZONTAL, blank.with(Input.BACK, Gesture.PRESS, Action.LEFT).navigationOrientations)
    }

    @Test
    fun onPortraitTheDashsMenusRunTheWayASchemeChangesThem() {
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
        Schemes.setOrder(context, address, Schemes.controls(context, address).modes.reversed())
        return Schemes.controls(context, address)
    }

    @Test
    fun theDashsButtonsFollowTheDefaultSchemeInEveryApp() {
        val address = cfmoto("00:00:00:00:01:02")
        val dpad = Schemes.controls(context, address)
        assertEquals(listOf(Action.UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), dpad.does(dpad.dash))
        assertEquals(mapOf(Input.VOICE to Action.BACK), dpad.dash.doublePress)
        Modes.choose(context, "maps", dpad.modes[1].id)
        assertEquals(dpad.modes[1], Modes.current(context, dpad, "maps"))
        assertEquals("the app's scheme reached the dash", false, HomeDash.pad?.layered)
        val navigation = navigating(address)
        assertEquals(listOf(Action.UP, Action.SELECT, Action.DOWN, Action.BACK, Action.SELECT), navigation.does(navigation.dash))
        assertEquals(emptyMap<Input, Action>(), navigation.dash.doublePress)
        for (controls in listOf(dpad, navigation)) assertEquals(mapOf(Input.VOICE to Action.CLOSE_DASH), controls.dash.longPress)
    }

    @Test
    fun whatOpensTheDashIsTheDevicesAndNoSchemeCanUseIt() {
        val (address, other) = cfmoto("00:00:00:00:01:15") to cfmoto("00:00:00:00:01:16")
        val custom = Schemes.add(context, address, Schemes.controls(context, address).default)
            .with(Input.VOICE, Gesture.HOLD, Action.PLAY_PAUSE)
        Schemes.save(context, custom)
        fun controls() = Schemes.controls(context, address)
        fun mine() = controls().mode(custom.id)
        for (press in controls().type.dashChoices) {
            Schemes.setDashPress(context, address, press)
            assertEquals(press, controls().dashPress)
            for (mode in controls().modes) {
                val opens = Input.entries.flatMap { input -> Gesture.entries.map { ButtonPress(input, it) } }.filter { mode.action(it) == Action.DASH }
                assertEquals("${mode.title.text(context)} with $press", setOf(press), opens.filter { it.input != Input.HOME }.toSet())
            }
        }
        val (once, twice, hold) = Gesture.entries.map { ButtonPress(Input.VOICE, it) }
        Schemes.setDashPress(context, address, twice)
        assertEquals("a built-in's Back moves", Action.BACK, controls().default.action(hold))
        assertEquals(Action.PLAY_PAUSE, mine().action(hold))
        Schemes.setDashPress(context, address, once)
        assertEquals(Action.SELECT, controls().default.action(hold))
        assertEquals("right selects in the dash", Action.SELECT, controls().dash.action(Input.SELECT))
        Schemes.setDashPress(context, address, hold)
        assertEquals("what it hid comes back", Action.BACK, mine().action(twice))
        Schemes.use(context, address, "maps", custom.id)
        Schemes.change(context, address, "maps", ButtonPress(Input.UP, Gesture.PRESS), Action.F5)
        Schemes.setDashPress(context, address, once)
        val controls = controls()
        assertEquals("changing a button loses it", Action.PLAY_PAUSE, Schemes.used(context, address, controls, "maps").action(hold))
        assertEquals("the one it came from changed", Action.UP, mine().action(Input.UP))
        assertEquals("another device's changed", hold, Schemes.controls(context, other).dashPress)
    }

    private val up = ButtonPress(Input.UP, Gesture.PRESS)

    @Test
    fun changingAButtonGivesThatAppCustomButtons() {
        val address = cfmoto("00:00:00:00:01:18")
        fun controls() = Schemes.controls(context, address)
        fun used(app: String?) = Schemes.used(context, address, controls(), app)
        fun styles(app: String?) = controls().within(app).names()
        val (dpad, navigation) = controls().modes
        Schemes.use(context, address, "maps", dpad.id)
        assertEquals("one given the default by name", setOf("maps"), Schemes.apps(context, address))
        Schemes.change(context, address, "maps", up, Action.VOLUME_UP)
        Schemes.change(context, address, "maps", ButtonPress(Input.VOICE, Gesture.TWICE), Action.MUTE)
        assertEquals(listOf(Action.VOLUME_UP, Action.RIGHT, Action.DOWN, Action.LEFT, Action.SELECT), controls().does(used("maps")))
        assertEquals(Action.MUTE, used("maps").doublePress[Input.VOICE])
        assertEquals(UiR.drawable.ic_sl_mode_custom, controls().icon(used("maps")))
        assertEquals(listOf(dpad, dpad), listOf(used(null), used("music")))
        assertEquals(listOf("D-pad", "Navigation", "Custom"), styles("maps"))
        for (app in listOf("music", null)) assertEquals(listOf("D-pad", "Navigation"), styles(app))

        Schemes.use(context, address, "maps", navigation.id)
        assertEquals("it lost its custom ones", listOf("D-pad", "Navigation", "Custom"), styles("maps"))
        Schemes.change(context, address, "maps", up, Action.F5)
        assertEquals(listOf(Action.F5, Action.SELECT, Action.NEXT, Action.BACK, Action.SELECT), controls().does(used("maps")))
        assertEquals(listOf("D-pad", "Navigation", "Custom"), styles("maps"))

        Schemes.remove(context, address, "maps")
        assertEquals(dpad, used("maps"))
        assertEquals(listOf("D-pad", "Navigation"), names(address))
        assertEquals(emptySet<String>(), Schemes.apps(context, address))
    }

    @Test
    fun deletingACustomSchemeGoesBackToTheOneItWasMadeFrom() {
        val address = cfmoto("00:00:00:00:01:1B")
        fun controls() = Schemes.controls(context, address)
        fun used(app: String?) = Schemes.used(context, address, controls(), app)
        val (dpad, navigation) = controls().modes
        Schemes.use(context, address, "maps", dpad.id)
        Schemes.use(context, address, null, navigation.id)
        for (app in listOf(null, "maps")) Schemes.change(context, address, app, up, Action.VOLUME_UP)
        Schemes.use(context, address, "music", controls().default.id)
        Schemes.change(context, address, "radio", up, Action.MUTE)

        Schemes.delete(context, controls().own("maps")!!)
        assertEquals("it followed the default", dpad, used("maps"))
        assertEquals("the default changed with an app's", Action.VOLUME_UP, used(null).action(up))
        Schemes.delete(context, controls().own(null)!!)
        assertEquals(listOf(navigation, navigation), listOf(null, "music").map { used(it) })
        assertEquals("an app lost its own", Action.MUTE, used("radio").action(up))
        Schemes.delete(context, controls().own("radio")!!)
        assertEquals("made from the default's custom one", navigation, used("radio"))
        assertEquals(setOf("maps", "music", "radio"), Schemes.apps(context, address))
        assertEquals(setOf("D-pad", "Navigation"), names(address).toSet())
    }

    @Test
    fun aCustomSchemeFromBeforeBasesWereKeptGoesBackToItsTypesFirst() {
        val address = cfmoto("00:00:00:00:01:1C")
        fun controls() = Schemes.controls(context, address)
        val (dpad, navigation) = controls().modes
        Schemes.use(context, address, null, navigation.id)
        Schemes.change(context, address, null, up, Action.VOLUME_UP)
        Schemes.save(context, controls().own(null)!!.copy(base = null))
        Schemes.delete(context, controls().own(null)!!)
        assertEquals(dpad, controls().default)
    }

    @Test
    fun theDefaultsCustomButtonsReachAppsWithoutTheirOwn() {
        val address = cfmoto("00:00:00:00:01:19")
        fun controls() = Schemes.controls(context, address)
        fun used(app: String?) = Schemes.used(context, address, controls(), app)
        Schemes.use(context, address, "maps", controls().modes[1].id)
        Schemes.change(context, address, null, up, Action.VOLUME_UP)
        assertEquals(listOf(Action.VOLUME_UP, Action.PREVIOUS, Action.VOLUME_UP), listOf(null, "maps", "music").map { used(it).action(up) })
        assertEquals(listOf("D-pad", "Navigation", "Custom"), controls().within("maps").names())
        Schemes.change(context, address, "other", up, Action.MUTE)
        assertEquals(listOf("D-pad", "Navigation", "Default - Custom", "Custom"), controls().within("other").names())
        Schemes.remove(context, address, "other")
        Modes.choose(context, "maps", controls().default.id)
        assertEquals(Action.VOLUME_UP, used("maps").action(up))
        assertEquals("another device's", listOf("D-pad", "Navigation"), names(cfmoto("00:00:00:00:01:1A")))

        Schemes.use(context, address, null, controls().modes[1].id)
        assertEquals("an app can use what only the default could", listOf("D-pad", "Navigation"), controls().within("maps").names())
        Schemes.forget(context, address)
        assertEquals(listOf("D-pad", "Navigation"), names(cfmoto(address)))
    }

    @Test
    fun whatTheDashNeedsCantOpenIt() {
        fun choices(type: SwitchgearType) = type.dashChoices.map { it.input to it.gesture }
        assertEquals(Gesture.entries.map { Input.VOICE to it }, choices(SwitchgearType.CfmotoPad))
        val dial = SwitchgearType.Dial(setOf(Input.UP, Input.DOWN, Input.SELECT, Input.HOME))
        assertEquals(listOf(Input.SELECT to Gesture.TWICE, Input.SELECT to Gesture.HOLD), choices(dial))
        val chosen = ButtonPress(Input.SELECT, Gesture.PRESS)
        assertEquals("one its type lacks", dial.dashDefault, Controls(dial, dial.schemes, chosen).dashPress)
    }

    @Test
    fun theBasicsAreInTheDashsButtons() {
        val upDown = BasicHint(Basic.MOVE, setOf(PadPlace.UP, PadPlace.DOWN))
        val cfmoto = cfmoto("00:00:00:00:01:10")
        val pad = Schemes.controls(context, cfmoto)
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
        Schemes.declared(context, address, intArrayOf(23, 19, 20, 79, 6, 87, 88))
        val dial = Schemes.controls(context, address)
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
        Schemes.declared(context, address, intArrayOf(19, 20, 21, 22, 23, 4, 3))
        assertEquals(listOf("D-pad", "Navigation"), names(address))
        assertEquals(false, Schemes.controls(context, address).layered)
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
        val stepping = Scheme.Custom("mine", "Mine", type.schemes.first().actions + mapOf(Input.UP to Action.PREVIOUS, Input.DOWN to Action.NEXT))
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
        val pad = Schemes.controls(context, cfmoto("00:00:00:00:01:1B"))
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
                assertEquals(landscape, Schemes.active(context).layered)
            }
        } finally {
            HomeDash.landscape = false
        }
    }

    @Test
    fun withABackButtonADialsHomeOnlyOpensAndCloses() {
        val address = "00:00:00:00:01:13"
        Schemes.declared(context, address, intArrayOf(19, 20, 23, 4, 3))
        val controls = Schemes.controls(context, address)
        val dash = controls.dash
        assertEquals(Action.BACK to Action.CLOSE_DASH, dash.action(Input.BACK) to dash.action(Input.HOME))
        assertEquals("Back says so itself", listOf(Basic.MOVE, Basic.SELECT), controls.basics().map { it.basic })
    }

    @Test
    fun withNoOtherWayBackWhatOpensItGoesBack() {
        val address = "00:00:00:00:01:0A"
        Schemes.declared(context, address, intArrayOf(19, 20, 23, 3))
        val controls = Schemes.controls(context, address)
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
        Schemes.declared(context, address, intArrayOf(23, 19, 20, 79, 6, 87, 88))
        val controls = Schemes.controls(context, address)
        val mode = controls.modes.single()
        assertEquals(listOf("Navigation"), controls.names())
        assertEquals(Triple("Double press",PadPlace.MIDDLE, Gesture.TWICE), controls.opens())
        assertEquals(listOf("Select", "Double: Open dash/back"), controls.says(mode, PadPlace.MIDDLE))
        val dash = controls.dash
        assertEquals(Action.SELECT, dash.action(Input.SELECT))
        assertEquals(Action.BACK, dash.doublePress[Input.SELECT])
        assertEquals(Action.UP to Action.DOWN, dash.action(Input.UP) to dash.action(Input.DOWN))
        Schemes.setDashPress(context, address, ButtonPress(Input.SELECT, Gesture.HOLD))
        assertEquals(mapOf(Input.SELECT to Action.BACK), Schemes.controls(context, address).dash.longPress)
    }

    @Test
    fun trackButtonsSkipTracksUntilMapped() {
        val address = "00:00:00:00:01:0D"
        Schemes.declared(context, address, intArrayOf(23, 19, 20, 87, 88))
        val controls = Schemes.controls(context, address)
        val mode = controls.modes.single()
        assertEquals(listOf(Input.VOICE, Input.PREVIOUS_TRACK, Input.NEXT_TRACK), controls.layout.beside)
        assertEquals(Action.NEXT_TRACK, mode.action(Input.NEXT_TRACK))
        assertEquals(Action.NEXT_TRACK, controls.dash.action(Input.NEXT_TRACK))
        Schemes.save(context, Schemes.add(context, address, mode).with(Input.NEXT_TRACK, Gesture.PRESS, Action.NONE))
        val changed = Schemes.controls(context, address).modes.last()
        assertEquals(Action.NONE, changed.action(Input.NEXT_TRACK))
        assertEquals(Action.PREVIOUS_TRACK, changed.action(Input.PREVIOUS_TRACK))
    }

    @Test
    fun aCopyStartsAsTheSchemeItsOf() {
        val address = cfmoto("00:00:00:00:01:03")
        val navigation = Schemes.controls(context, address).modes[1]
        val copy = Schemes.add(context, address, navigation)
        val blank = Schemes.add(context, address, blank)
        assertEquals(listOf("D-pad", "Navigation", "Navigation copy", "Nothing copy"), names(address))
        assertEquals(navigation.actions, copy.actions)
        val controls = Schemes.controls(context, address)
        assertEquals(List(5) { Action.NONE }, controls.does(blank))
        assertEquals("a blank one opens the dash too", Action.DASH, controls.mode(blank.id).action(Input.VOICE, Gesture.HOLD))
        Schemes.add(context, address, navigation)
        assertEquals("Navigation copy 2", names(address).last())
    }

    @Test
    fun schemesKeepTheirOrderWithNewOnesLast() {
        val address = cfmoto("00:00:00:00:01:04")
        Schemes.setOrder(context, address, Schemes.controls(context, address).modes.reversed())
        val added = Schemes.add(context, address, blank)
        assertEquals(listOf("Navigation", "D-pad", "Nothing copy"), names(address))
        Schemes.setOrder(context, address, listOf(added) + Schemes.controls(context, address).modes.dropLast(1))
        assertEquals(listOf("Nothing copy", "Navigation", "D-pad"), names(address))
        Schemes.delete(context, added)
        assertEquals(listOf("D-pad", "Navigation"), names(address))
    }

    @Test
    fun namedSchemesAreSharedByDevicesWithTheSameSwitchgear() {
        val address = "00:00:00:00:01:06"
        Schemes.declared(context, address, intArrayOf(23, 4, 19, 20, 126))
        val added = Schemes.add(context, address, blank)
        assertEquals("knob", added.type)
        assertEquals(listOf("D-pad", "Navigation"), names(cfmoto("00:00:00:00:01:05")))
        Schemes.chooseType(context, address, SwitchgearType.CfmotoPad)
        assertEquals(DeviceSwitchgear.Known(SwitchgearType.CfmotoPad, DeviceSwitchgear.By.USER), Schemes.switchgear(context, address))
        assertEquals(listOf("D-pad", "Navigation"), names(address))
        Schemes.add(context, address, blank)
        assertEquals(listOf("D-pad", "Navigation", "Nothing copy"), names("00:00:00:00:01:05"))
    }

    @Test
    fun aCustomSchemeSendsAnyKeyAndSoundWorksInTheDash() {
        val address = "00:00:00:00:01:0E"
        Schemes.declared(context, address, intArrayOf(23, 19, 20, 21, 22, 87, 88))
        val scheme = Schemes.add(context, address, blank)
            .with(Input.UP, Gesture.HOLD, Action.F5)
            .with(Input.NEXT_TRACK, Gesture.PRESS, Action.VOLUME_UP)
            .with(Input.PREVIOUS_TRACK, Gesture.PRESS, Action.PAGE_UP)
        Schemes.save(context, scheme)
        Schemes.setOrder(context, address, listOf(scheme))
        val controls = Schemes.controls(context, address)
        assertEquals(scheme, controls.schemes.first())
        assertEquals(Action.F5, controls.default.action(Input.UP, Gesture.HOLD))
        assertEquals(Action.VOLUME_UP, controls.dash.action(Input.NEXT_TRACK))
        assertEquals(Action.PREVIOUS_TRACK, controls.dash.action(Input.PREVIOUS_TRACK))
    }

    @Test
    fun aTouchscreenAloneHasNoButtons() {
        val address = "00:00:00:00:01:0B"
        assertEquals(DeviceSwitchgear.Unheard, Schemes.switchgear(context, address))
        Schemes.declared(context, address, intArrayOf(126))
        assertEquals(DeviceSwitchgear.None, Schemes.switchgear(context, address))
    }

    private fun chosenBefore(address: String, id: String) {
        val prefs = Profiles.prefsOf(context, Profiles.default(context).id)
        prefs.edit().putString("mapping", id).putString("unit", """{"model":"FA85","address":"$address"}""").apply()
        // The default profile's choice goes to devices with none.
        Devices.setEnabled(context, address, "Bike", true)
    }

    @Test
    fun aSchemeChosenBeforeModesComesFirst() {
        val address = "00:00:00:00:01:07"
        chosenBefore(address, "cfmoto-1000mtx-standard")
        assertEquals(listOf("Navigation", "D-pad"), names(address))
        assertEquals("listed in the type's order", listOf("D-pad", "Navigation"), Schemes.controls(context, address).names())
    }

    @Test
    fun oneItsTypeLacksIsCopied() {
        val address = "00:00:00:00:01:0F"
        chosenBefore(address, "direct")
        assertEquals(listOf("D-pad copy", "D-pad", "Navigation"), names(address))
        assertEquals(Scheme.DPAD.actions, Schemes.controls(context, address).schemes[0].actions)
    }

    @Test
    fun homeSavedInACustomSchemeBecomesWhatOpensTheDash() {
        assertEquals(Action.DASH, Action.saved("HOME"))
        assertEquals(Action.BACK, Action.saved("BACK"))
        assertNull(Action.saved("NAVBAR"))
        val address = "00:00:00:00:01:17"
        Profiles.global(context).edit()
            .putString("profiles_custom", """[{"id":"mine","name":"Mine","actions":{"VOICE":"SELECT"},"double":{"VOICE":"HOME"}}]""").apply()
        chosenBefore(address, "mine")
        val controls = Schemes.controls(context, address)
        assertEquals("mine", controls.default.id)
        assertEquals(ButtonPress(Input.VOICE, Gesture.TWICE), controls.dashPress)
    }

    @Test
    fun eachAppKeepsItsModeAndNewOnesGetTheDefault() {
        val address = cfmoto("00:00:00:00:01:08")
        val controls = Schemes.controls(context, address)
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
        val (dpad, navigation) = Schemes.controls(context, address).modes
        Schemes.use(context, address, "music", dpad.id)
        assertEquals("Default - D-pad", inUse("maps"))
        HomeDash.named = null
        Schemes.use(context, address, null, navigation.id)
        assertEquals("D-pad", inUse("music"))
        assertEquals("Default - Navigation", inUse("maps"))
        assertNull(HomeDash.named)
        assertEquals(AppOverride.NONE, AppOverrides.of(context, address, "maps"))
        Schemes.change(context, address, null, ButtonPress(Input.VOICE, Gesture.PRESS), Action.MUTE)
        assertEquals("Default - Custom", inUse("maps"))
    }

    @Test
    fun anAppsModeIsItsDevicesAlone() {
        fun mode(address: String): String {
            cfmoto(address)
            return Modes.current(context, Schemes.active(context), "maps").title.text(context)
        }
        val (one, other) = listOf("00:00:00:00:01:12", "00:00:00:00:01:13")
        mode(one)
        Modes.next(context, "maps")
        assertEquals(listOf("Navigation", "D-pad", "Navigation"), listOf(one, other, one).map(::mode))
    }
}
