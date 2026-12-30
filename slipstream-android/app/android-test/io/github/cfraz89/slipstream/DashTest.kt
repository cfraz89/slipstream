package io.github.cfraz89.slipstream

import android.graphics.Color
import android.graphics.Rect
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_HOME
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import io.github.cfraz89.slipstream.HomeDisplay.Companion.HEIGHT
import io.github.cfraz89.slipstream.HomeDisplay.Companion.WIDTH
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.QuickSetting
import io.github.cfraz89.slipstream.launcher.Section
import io.github.cfraz89.slipstream.launcher.Theme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The dash by the device's switchgear, in D-pad mode. */
@RunWith(AndroidJUnit4::class)
class DashTest {
    @get:Rule val home = HomeDisplay()
    private val whole = Rect(0, 0, WIDTH, HEIGHT)

    private fun key(code: Int, down: Boolean) = home.key(code, down)

    private fun press(code: Int) = home.press(code)

    private fun awaitPlace(what: String, check: (Place?) -> Boolean) = home.waitFor(what, 5_000) { check(HomeDash.place) }

    /** [app] over home, the dash closed. */
    private fun awaitApp(app: String) = home.waitFor("$app in front") {
        Dash.front == app && home.bounds(app) != null && !HomeDash.isOpen && HomeDash.covered
    }

    private fun openFirstFavourite() {
        // Another app may be the previous one, where the apps start.
        var from: Place? = null
        awaitPlace("the first favourite") {
            if (it is Place.OnItem && it.section == Section.SHORTCUTS && it.index == 0) return@awaitPlace true
            if (it != from && HomeDash.apps.isNotEmpty()) {
                from = it
                press(KEYCODE_DPAD_DOWN)
            }
            HomeDash.apps.size == 1
        }
        press(KEYCODE_DPAD_CENTER)
        awaitApp(APP)
    }

    /** Until [APP] draws, Android has no snapshot of it. */
    private fun awaitDrawn() = home.waitFor("$APP to draw") { HomeDash.snapshot(APP) != null }

    @Test
    fun itShowsOverTheWholeDisplayWithNoApp() {
        home.waitFor("the dash on home, not over it") { home.dashOnHomeAt(whole) && !home.showsAt(whole) }
        assertEquals(Place.Start(Section.SHORTCUTS), HomeDash.place)
        press(KEYCODE_HOME)
        press(KEYCODE_BACK)
        Thread.sleep(SETTLE_MS)
        assertTrue("it closed with no app behind", HomeDash.isOpen)
    }

    /** Past the dash, as a keyboard or an app sends it. */
    @Test
    fun androidsBackLeavesHomeOpen() {
        home.awaitKeys(APP_ID)
        DeviceDisplay.key(home.context, KEYCODE_BACK)
        Thread.sleep(SETTLE_MS)
        assertTrue("home closed", home.taskVisible(HomeDisplay.LAUNCHER))
    }

    @Test
    fun selectOpensAFavouriteFullScreen() {
        openFirstFavourite()
        home.waitFor("$APP filling the display") { home.bounds(APP) == whole }
        home.waitFor("the dash's window to go") { !home.showsAt(whole) }
        val recent = Dash.seen.recent
        assertTrue(APP in recent)
        assertFalse(APP_ID in recent)
    }

    @Test
    fun homeOpensItOverTheAppAndHomeOrBackClosesIt() {
        openFirstFavourite()
        for (close in listOf(KEYCODE_HOME, KEYCODE_BACK)) {
            press(KEYCODE_HOME)
            awaitPlace("the dash") { it == Place.Start(Section.SHORTCUTS) }
            home.waitFor("the dash's window") { home.showsAt(whole) }
            assertTrue("$APP left", Dash.seen.covered)
            press(close)
            awaitApp(APP)
        }
    }

    @Test
    fun itHidesTheNavbarAndNotTheStatusBar() {
        val (navbar, status) = HomeBars.current!!.panels
        fun awaitBars(navbarShows: Boolean) = home.waitFor("the status bar, the navbar showing: $navbarShows") {
            listOf(navbar.rect, navbar.flat!!).any(home::showsAt) == navbarShows &&
                listOf(status.rect, status.flat!!).any(home::showsAt)
        }
        awaitBars(navbarShows = false)
        openFirstFavourite()
        awaitBars(navbarShows = true)
        press(KEYCODE_HOME)
        awaitBars(navbarShows = false)
        press(KEYCODE_HOME)
        awaitBars(navbarShows = true)
    }

    @Test
    fun appsDrawNoScrimUnderTheNavbar() {
        assumeTrue("The flag is Android 16's", Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA)
        openFirstFavourite()
        val navbar = HomeBars.current!!.panels.first().flat!!
        val sources = home.sh("dumpsys window").lines().filter { "type=navigationBars" in it && "frame=${navbar.toShortString()}" in it }
        assertTrue("$navbar: $sources", sources.isNotEmpty() && sources.all { "SUPPRESS_SCRIM" in it })
    }

    @Test
    fun homeThenSelectSwapsWithThePreviousApp() {
        val other = home.otherApp()
        openFirstFavourite()
        DeviceDisplay.switchTo(home.context, other)
        fun swap(from: String, to: String) {
            awaitApp(from)
            home.waitFor("$to as the previous app") { HomeDash.previous?.let(Taskbar::appOf) == to }
            press(KEYCODE_HOME)
            press(KEYCODE_DPAD_CENTER)
        }
        swap(other, APP)
        swap(APP, other)
        awaitApp(other)
    }

    @Test
    fun itReturnsWhenTheAppCloses() {
        openFirstFavourite()
        for (app in Dash.seen.recent) home.sh("am force-stop $app")
        home.waitFor("the dash") { HomeDash.isOpen }
    }

    @Test
    fun anAppClosingLeavesTheDashAndNotTheAppBefore() {
        val other = home.otherApp()
        openFirstFavourite()
        for ((under, over) in listOf(APP to other, other to APP)) {
            DeviceDisplay.switchTo(home.context, under)
            awaitApp(under)
            DeviceDisplay.switchTo(home.context, over)
            awaitApp(over)
            home.sh("am force-stop $over")
            home.waitFor("the dash with $under left under it", 5_000) { home.dashOnHomeAt(whole) && Dash.seen.recent.first() == under }
            // It can be opened again at once.
            DeviceDisplay.switchTo(home.context, over)
            home.waitFor("$over again", 4_000) { Dash.front == over }
        }
    }

    @Test
    fun aButtonOnHomeWorksTheDashThoughAnAppIsOnItsWay() {
        HomeDash.close()
        press(KEYCODE_DPAD_DOWN)
        // Well before it returns by itself.
        home.waitFor("the dash", 2_000) { HomeDash.isOpen }
    }

    @Test
    fun leftAndRightGoRoundTheMenus() {
        val menus = Section.entries
        for ((key, order) in listOf(KEYCODE_DPAD_RIGHT to menus.drop(1) + menus.first(), KEYCODE_DPAD_LEFT to menus.reversed())) {
            for (section in order) {
                press(key)
                awaitPlace("$section") { it == Place.Start(section) }
            }
        }
    }

    @Test
    fun anAppLeftHasASnapshot() {
        openFirstFavourite()
        awaitDrawn()
        home.clear()
        home.waitFor("a snapshot of $APP", 5_000) { HomeDash.snapshot(APP) != null }
        assertNull(HomeDash.snapshot("no.such.app"))
    }

    @Test
    fun anAppOnlyOpenedOnThePhoneHasItsSnapshot() {
        val app = home.otherApp()
        home.sh("am start -W --display 0 -n ${home.launcher(app).flattenToString()}")
        home.waitFor("$app on the phone") { home.sh("dumpsys activity activities").lines().any { "ResumedActivity" in it && app in it } }
        // Recents' is taken as it's left.
        Thread.sleep(SETTLE_MS)
        home.sh("input -d 0 keyevent KEYCODE_HOME")
        home.waitFor("the phone's snapshot of $app", 10_000) { HomeDash.snapshot(app) != null }
        assertNull("it's on the display", home.bounds(app))
    }

    @Test
    fun goingPastTheLastMenuReturnsToTheApp() {
        openFirstFavourite()
        press(KEYCODE_HOME)
        awaitPlace("the dash") { it == Place.Start(Section.SHORTCUTS) }
        repeat(Section.entries.size) { press(KEYCODE_DPAD_RIGHT) }
        awaitApp(APP)
    }

    @Test
    fun aModeIsNewUntilThreeThingsAreChosenInIt() {
        val prefs = Profiles.global(home.context)
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith("switchgear_uses:") }.forEach(::remove) }.commit()
        Dash.readControls(home.context)
        openFirstFavourite()
        home.waitFor("how to open the dash", 5_000) { HomeDash.mode != null }
        repeat(2) {
            assertEquals(true, HomeDash.pad?.isNew)
            press(KEYCODE_HOME)
            home.select(HomeDash.apps.first { Taskbar.appOf(it.entry) == APP }.entry)
            awaitApp(APP)
        }
        home.waitFor("the mode not to be new", 5_000) { HomeDash.pad?.isNew == false }
    }

    @Test
    fun aTouchHidesTheTipsUntilAButtonIsPressed() {
        press(KEYCODE_DPAD_DOWN)
        home.waitFor("the buttons in use") { !HomeDash.byTouch }
        val touch = DeviceDisplay.touch(0, 0, WIDTH, HEIGHT)
        // Android loses or moves one during home's animation.
        Thread.sleep(SETTLE_MS)
        // The margin, where nothing is chosen.
        for (action in listOf(Touch.DOWN, Touch.UP)) touch.touch(action, 0, 2f, HEIGHT / 2f)
        home.waitFor("the touch") { HomeDash.byTouch }
        press(KEYCODE_DPAD_DOWN)
        home.waitFor("the buttons in use again") { !HomeDash.byTouch }
        Dash.toggle(home.context)
        assertTrue("the navbar isn't a touch", HomeDash.byTouch)
    }

    @Test
    fun choosingAModeReturnsToTheApp() {
        openFirstFavourite()
        assertEquals("D-pad", HomeDash.pad?.current?.name)
        fun choose(vararg keys: Int) {
            press(KEYCODE_HOME)
            openSetting(QuickSetting.MAPPING)
            keys.forEach(::press)
            press(KEYCODE_DPAD_CENTER)
            awaitApp(APP)
        }
        choose(KEYCODE_DPAD_DOWN)
        home.waitFor("Navigation mode") { HomeDash.pad?.current?.name == "Navigation" }
        Modes.next(home.context, APP)
        assertEquals("D-pad", HomeDash.pad?.current?.name)
        choose()
        Thread.sleep(SETTLE_MS)
        assertEquals("it didn't start on the mode in use", "D-pad", HomeDash.pad?.current?.name)
    }

    @Test
    fun inNavigationItOpensOnTheMenuBar() {
        val context = home.context
        val navigation = Mappings.active(context).modes.first { it.name == "Navigation" }.id
        fun awaitMenu(section: Section) = awaitPlace("$section in the menu bar") { it == Place.OnMenu(section) }
        try {
            Modes.choose(context, null, navigation)
            awaitMenu(Section.SHORTCUTS)
            Modes.choose(context, APP, navigation)
            DeviceDisplay.switchTo(context, APP)
            awaitApp(APP)
            press(KEYCODE_HOME)
            awaitMenu(Section.SHORTCUTS)
            press(KEYCODE_DPAD_DOWN)
            awaitMenu(Section.ALL_APPS)
            // There's nothing to go into until they've loaded, which is slow just after a boot.
            home.waitFor("the apps") {
                if (HomeDash.place == Place.OnMenu(Section.ALL_APPS)) press(KEYCODE_DPAD_RIGHT)
                Thread.sleep(500)
                HomeDash.place == Place.Start(Section.ALL_APPS)
            }
            press(KEYCODE_DPAD_LEFT)
            awaitMenu(Section.ALL_APPS)
            press(KEYCODE_DPAD_LEFT)
            awaitApp(APP)
            press(KEYCODE_HOME)
            awaitMenu(Section.SHORTCUTS)
            press(KEYCODE_DPAD_RIGHT)
            awaitPlace("the shortcuts") { it == Place.Start(Section.SHORTCUTS) }
            press(KEYCODE_HOME)
            awaitApp(APP)
            home.sh("am force-stop $APP")
            home.waitFor("the dash on home") { home.dashOnHomeAt(whole) }
            awaitMenu(Section.SHORTCUTS)
        } finally {
            for (app in listOf(null, APP)) Modes.choose(context, app, Mapping.DPAD.id)
        }
    }

    /** From the first menu. */
    private fun openSetting(setting: QuickSetting) {
        press(KEYCODE_DPAD_LEFT)
        awaitPlace("settings") { it == Place.Start(Section.SETTINGS) }
        home.select(setting.name)
        awaitPlace("$setting's layer") { it == Place.Within(Section.SETTINGS, setting.name) }
    }

    @Test
    fun soundIsTheDevicesAndFollowsThePhonesSettings() {
        val address = home.knownDevice()
        fun choose(output: SoundOutput) = Devices.edit(home.context, address, "") { it.copy(sound = output) }
        fun awaitSound(output: SoundOutput) = home.waitFor("$output") {
            Devices.sound(home.context, address) == output && HomeDash.settings?.sound?.output == output
        }
        try {
            home.inSession(address) {
                Devices.edit(home.context, address, "") { it.copy(label = "Barbie") }
                awaitSound(SoundOutput.DEVICE)
                home.waitFor("the device's name") { HomeDash.settings?.sound?.title(SoundOutput.DEVICE) == "Barbie" }
                openSetting(QuickSetting.SOUND)
                press(KEYCODE_DPAD_DOWN)
                press(KEYCODE_DPAD_CENTER)
                awaitSound(SoundOutput.PHONE)
                choose(SoundOutput.DEVICE)
                awaitSound(SoundOutput.DEVICE)
                Session.current!!.takesSound(false)
                home.waitFor("no choice of sound") { HomeDash.settings?.let { it.sound == null } == true }
            }
        } finally {
            Devices.edit(home.context, address, "") { it.copy(label = null, sound = SoundOutput.DEVICE, takesSound = null) }
        }
    }

    private fun night() = home.sh("cmd uimode night").substringAfter("Night mode: ").trim()

    @Test
    fun eachThemeIsThePhonesUntilTheSessionEnds() {
        val phones = "custom_schedule"
        val profile = Profiles.default(home.context).id
        home.sh("cmd uimode night $phones")
        try {
            home.inSession(home.knownDevice(), after = {
                home.waitFor("the phone's theme back") { night() == phones }
                assertEquals("the profile's was forgotten", Theme.DARK, PhoneTheme.chosen(home.context, profile))
            }) {
                // As the phone's settings do.
                for ((theme, night) in listOf(Theme.DARK to "yes", Theme.SYSTEM to phones)) {
                    PhoneTheme.choose(home.context, profile, theme)
                    home.waitFor("$theme from the phone's settings") { night() == night && HomeDash.settings?.theme == theme }
                }
                openSetting(QuickSetting.THEME)
                fun choose(theme: Theme, night: String, vararg keys: Int) {
                    keys.forEach(::press)
                    press(KEYCODE_DPAD_CENTER)
                    home.waitFor("$theme") { night() == night && HomeDash.settings?.theme == theme }
                    awaitPlace("the theme's row") { (it as? Place.OnItem)?.key == QuickSetting.THEME.name }
                    press(KEYCODE_DPAD_CENTER)
                }
                // Each time from the one in use, System at first.
                choose(Theme.LIGHT, "no", KEYCODE_DPAD_DOWN)
                choose(Theme.DARK, "yes", KEYCODE_DPAD_DOWN)
                choose(Theme.SYSTEM, phones, KEYCODE_DPAD_DOWN)
                choose(Theme.DARK, "yes", KEYCODE_DPAD_UP)
            }
            home.waitFor("the profile's theme in the next session") { night() == "yes" }
        } finally {
            PhoneTheme.choose(home.context, profile, Theme.SYSTEM)
            PhoneTheme.giveBack(home.context)
            home.sh("cmd uimode night no")
        }
    }

    @Test
    fun theDashAndBarsAreDrawnInTheTheme() {
        val status = Rect(0, 0, WIDTH, HomeBars.current!!.dashTop)
        try {
            for (theme in listOf(Theme.LIGHT, Theme.DARK, Theme.LIGHT)) {
                PhoneTheme.show(home.context, theme)
                for ((what, window) in mapOf("dash" to whole, "status bar" to status)) {
                    home.waitFor("the $what in $theme", 5_000) {
                        home.drawnAt(window)?.let { Color.luminance(it) > 0.5f } == (theme == Theme.LIGHT)
                    }
                }
            }
        } finally {
            PhoneTheme.giveBack(home.context)
        }
    }

    @Test
    fun scaleStepsAndTheDashStaysWhereItIsAsTheDisplayReopens() {
        val address = home.knownDevice()
        try {
            home.inSession(address) {
                home.waitFor("the display") { density() == HomeDisplay.DENSITY }
                openSetting(QuickSetting.SCALE)
                val place = HomeDash.place
                press(KEYCODE_DPAD_UP)
                Thread.sleep(DeviceScale.LIVE_SETTLE_MS / 2)
                press(KEYCODE_DPAD_UP)
                val pressed = SystemClock.uptimeMillis()
                home.waitFor("both steps", 5_000) { ScreenStream.scale(home.context, address) == 150 }
                val seen = mutableSetOf<Int?>()
                val larger = HomeDisplay.DENSITY * 3 / 2
                home.waitFor("the display at its new scale") { density().also(seen::add) == larger }
                assertTrue("it didn't wait for more", SystemClock.uptimeMillis() - pressed >= DeviceScale.LIVE_SETTLE_MS)
                assertTrue("each step changed it: $seen", seen.filterNotNull().all { it == HomeDisplay.DENSITY || it == larger })
                home.waitFor("the dash") { HomeDash.hosted && home.dashOnHomeAt(whole) }
                assertEquals(place, HomeDash.place)
            }
            assertEquals("it came back twice", Place.Start(Section.SHORTCUTS), HomeDash.place)
        } finally {
            DevicePrefs.put(home.context, address, ScreenStream.KEY_SCALE, null)
        }
    }

    /** The device's display's, by home on it; null between two. */
    private fun density(): Int? {
        val display = Shell.displayId ?: return null
        return home.sh("am stack list").substringAfter("displayId=$display ", "").let { DPI.find(it)?.groupValues?.get(1)?.toInt() }
    }

    @Test
    fun disconnectAsksFirst() {
        val disconnect = HomeDash.disconnect
        var asked = 0
        HomeDash.disconnect = { asked++ }
        try {
            openSetting(QuickSetting.DISCONNECT)
            press(KEYCODE_DPAD_DOWN)
            press(KEYCODE_DPAD_CENTER)
            Thread.sleep(SETTLE_MS)
            assertEquals("cancel disconnected", 0, asked)
            press(KEYCODE_DPAD_CENTER)
            press(KEYCODE_DPAD_CENTER)
            home.waitFor("disconnecting") { asked == 1 }
        } finally {
            HomeDash.disconnect = disconnect
        }
    }

    /** By the switchgear, a button beside the pad. */
    @Test
    fun aMappedVolumeButtonWorksInAnAppAndTheDashAndRepeats() {
        // Android 14 withholds focus from an app opened during home's animation.
        Thread.sleep(SETTLE_MS)
        openFirstFavourite()
        val context = home.context
        val button = Input.NEXT_TRACK
        fun switchgear(down: Boolean) = Switchgear.key(context, button.code, down)
        val audio = context.getSystemService(AudioManager::class.java)
        fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        fun awaitVolume(what: String, check: (Int) -> Boolean) = home.waitFor("$what, from ${volume()}", 5_000) { check(volume()) }
        /** Steps still on their way from a held button may follow a change. */
        fun quieten() = awaitVolume("quiet") {
            if (it != 1) audio.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
            it == 1
        }
        /** In silence, a first press only shows the slider, as do ones held until the app has focus. */
        fun tapUntilLouder(where: String) = home.waitFor("a step up in $where") {
            switchgear(true)
            switchgear(false)
            Thread.sleep(700)
            volume() >= 2
        }
        val before = volume()
        val address = "AA:BB:CC:00:00:01"
        Mappings.identified(context, DeviceIdentity("Bike", null, null, null, address = address))
        val mapping = Mappings.add(context, address).with(button, Gesture.PRESS, Action.VOLUME_UP)
        Mappings.save(context, mapping)
        Modes.choose(context, APP, mapping.id)
        try {
            quieten()
            tapUntilLouder("the app")
            switchgear(true)
            awaitVolume("steps up while held") { it >= 5 }
            switchgear(false)
            Dash.open(context)
            awaitPlace("the dash") { it != null }
            quieten()
            tapUntilLouder("the dash")
        } finally {
            switchgear(false)
            Mappings.delete(context, mapping)
            Modes.choose(context, APP, Mapping.DPAD.id)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, before, 0)
        }
    }

    @Test
    fun aHeldArrowRepeats() {
        press(KEYCODE_DPAD_RIGHT)
        key(KEYCODE_DPAD_DOWN, true)
        val seen = mutableSetOf<Place>()
        home.waitFor("a few apps", 5_000) {
            HomeDash.place?.let(seen::add)
            seen.size > 2
        }
        key(KEYCODE_DPAD_DOWN, false)
        Thread.sleep(SETTLE_MS)
        val rested = HomeDash.place
        Thread.sleep(SETTLE_MS)
        assertEquals("still moving", rested, HomeDash.place)
    }

    @Test
    fun anAppLeftOnTheDisplayCarriesOnInTheNextSession() {
        openFirstFavourite()
        home.reconnect()
        awaitApp(APP)
        Thread.sleep(SETTLE_MS)
        assertFalse("the dash opened over it", HomeDash.isOpen)
    }

    @Test
    fun aPressAsTheDisplayOpensIsKept() {
        press(KEYCODE_DPAD_RIGHT)
        home.reconnectWithoutHome {
            assertEquals("the last session's menu", Place.Start(Section.SHORTCUTS), HomeDash.place)
            press(KEYCODE_DPAD_LEFT)
            awaitPlace("settings") { it == Place.Start(Section.SETTINGS) }
        }
        assertEquals(Place.Start(Section.SETTINGS), HomeDash.place)
    }

    private companion object {
        const val SETTLE_MS = 1_500L
        val DPI = Regex(" ([0-9]+)dpi ")
    }
}
