package io.github.cfraz89.slipstream

import android.graphics.Rect
import android.media.AudioManager
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_HOME
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import io.github.cfraz89.slipstream.HomeDisplay.Companion.HEIGHT
import io.github.cfraz89.slipstream.HomeDisplay.Companion.WIDTH
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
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
    fun goingPastTheLastMenuReturnsToTheApp() {
        openFirstFavourite()
        press(KEYCODE_HOME)
        awaitPlace("the dash") { it == Place.Start(Section.SHORTCUTS) }
        repeat(HomeDash.sections.size) { press(KEYCODE_DPAD_RIGHT) }
        awaitApp(APP)
    }

    @Test
    fun choosingAModeReturnsToTheApp() {
        openFirstFavourite()
        assertEquals("D-pad", HomeDash.pad?.current?.name)
        fun choose(vararg keys: Int) {
            press(KEYCODE_HOME)
            press(KEYCODE_DPAD_LEFT)
            awaitPlace("the modes") { it == Place.Start(Section.BUTTONS) }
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
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
            awaitVolume("quiet") { it == 1 }
            tapUntilLouder("the app")
            switchgear(true)
            awaitVolume("steps up while held") { it >= 5 }
            switchgear(false)
            Dash.open(context)
            awaitPlace("the dash") { it != null }
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
            awaitVolume("quiet") { it == 1 }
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
