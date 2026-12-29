package io.github.cfraz89.slipstream

import android.graphics.Color
import android.graphics.Rect
import android.media.AudioManager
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The dash by the device's switchgear, in D-pad mode. */
@RunWith(AndroidJUnit4::class)
class DashTest {
    @get:Rule val home = HomeDisplay()
    private val whole = Rect(0, 0, WIDTH, HEIGHT)

    private fun key(code: Int, down: Boolean) = Switchgear.key(home.context, code, down)

    private fun press(code: Int) {
        key(code, true)
        key(code, false)
    }

    private fun awaitPlace(what: String, check: (Place?) -> Boolean) = home.waitFor(what, 5_000) { check(HomeDash.place) }

    /** [app] over home, the dash closed. */
    private fun awaitApp(app: String) = home.waitFor("$app in front") {
        Dash.front == app && home.bounds(app) != null && !HomeDash.isOpen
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
        home.waitFor("the dash's window") { home.showsAt(whole) }
        assertEquals(Place.Start(Section.SHORTCUTS), HomeDash.place)
        press(KEYCODE_HOME)
        press(KEYCODE_BACK)
        Thread.sleep(SETTLE_MS)
        assertTrue("it closed with no app behind", HomeDash.isOpen)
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
        // Back goes by way of the menu bar.
        for (close in listOf(listOf(KEYCODE_HOME), listOf(KEYCODE_BACK, KEYCODE_BACK))) {
            press(KEYCODE_HOME)
            awaitPlace("the dash") { it == Place.Start(Section.SHORTCUTS) }
            home.waitFor("the dash's window") { home.showsAt(whole) }
            assertTrue("$APP left", Dash.seen.covered)
            close.forEach(::press)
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

    /** From the first menu. */
    private fun openSetting(setting: QuickSetting) {
        press(KEYCODE_DPAD_LEFT)
        awaitPlace("settings") { it == Place.Start(Section.SETTINGS) }
        repeat(setting.ordinal) { press(KEYCODE_DPAD_DOWN) }
        press(KEYCODE_DPAD_CENTER)
        awaitPlace("$setting's layer") { it == Place.Within(Section.SETTINGS, setting.name) }
    }

    private fun night() = home.sh("cmd uimode night").substringAfter("Night mode: ").trim()

    /** The device its settings are for. */
    private fun knowDevice() {
        val prefs = Profiles.global(home.context)
        if (DevicePrefs.current(home.context) == null) prefs.edit().putString("last_unit", "AA:BB:CC:00:00:02").commit()
    }

    @Test
    fun aThemeIsThePhonesUntilGivenBack() {
        knowDevice()
        home.sh("cmd uimode night custom_schedule")
        try {
            openSetting(QuickSetting.THEME)
            // System is in use.
            press(KEYCODE_DPAD_UP)
            press(KEYCODE_DPAD_CENTER)
            home.waitFor("the dark theme") { night() == "yes" && HomeDash.settings?.theme == Theme.DARK }
            assertTrue(HomeDash.isOpen)
            home.reconnect()
            assertEquals("yes", night())
            PhoneTheme.giveBack(home.context)
            assertEquals("custom_schedule", night())
        } finally {
            PhoneTheme.choose(home.context, Theme.SYSTEM)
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
        knowDevice()
        val address = DevicePrefs.current(home.context)!!
        try {
            openSetting(QuickSetting.SCALE)
            val before = HomeDash.settings?.scale?.label
            press(KEYCODE_DPAD_UP)
            home.waitFor("a larger scale") { HomeDash.settings?.scale?.label != before }
            val place = HomeDash.place
            Dash.staysOpen()
            home.reconnect()
            assertEquals(place, HomeDash.place)
            home.reconnect()
            assertEquals("it came back twice", Place.Start(Section.SHORTCUTS), HomeDash.place)
        } finally {
            DevicePrefs.put(home.context, address, ScreenStream.KEY_SCALE, null)
        }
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

    private companion object {
        const val SETTLE_MS = 1_500L
    }
}
