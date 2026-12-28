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
import io.github.cfraz89.slipstream.launcher.HomeOverlay
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The overlay by the phone remote's d-pad, whose home key is the bike's middle button. */
@RunWith(AndroidJUnit4::class)
class OverlayTest {
    @get:Rule val home = HomeDisplay()
    private val whole = Rect(0, 0, WIDTH, HEIGHT)

    private fun key(code: Int, down: Boolean) = DeviceDisplay.remote(home.context, code, down)

    private fun press(code: Int) {
        key(code, true)
        key(code, false)
    }

    private fun awaitPlace(what: String, check: (Place?) -> Boolean) = home.waitFor(what, 5_000) { check(HomeOverlay.place) }

    /** [app] over home, the overlay closed. */
    private fun awaitApp(app: String) = home.waitFor("$app in front") {
        Overlay.front == app && home.bounds(app) != null && !HomeOverlay.isOpen
    }

    private fun openFirstFavourite() {
        // Another app may be the previous one, where the apps start.
        var from: Place? = null
        awaitPlace("the first favourite") {
            if (it is Place.OnItem && it.section == Section.SHORTCUTS && it.index == 0) return@awaitPlace true
            if (it != from && HomeOverlay.apps.isNotEmpty()) {
                from = it
                press(KEYCODE_DPAD_DOWN)
            }
            HomeOverlay.apps.size == 1
        }
        press(KEYCODE_DPAD_CENTER)
        awaitApp(APP)
    }

    @Test
    fun itShowsOverTheWholeDisplayWithNoApp() {
        home.waitFor("the overlay's window") { home.showsAt(whole) }
        assertEquals(Place.Start(Section.SHORTCUTS), HomeOverlay.place)
        press(KEYCODE_HOME)
        press(KEYCODE_BACK)
        Thread.sleep(SETTLE_MS)
        assertTrue("it closed with no app behind", HomeOverlay.isOpen)
    }

    @Test
    fun selectOpensAFavouriteFullScreen() {
        openFirstFavourite()
        home.waitFor("$APP filling the display") { home.bounds(APP) == whole }
        home.waitFor("the overlay's window to go") { !home.showsAt(whole) }
        val recent = Overlay.seen.recent
        assertTrue(APP in recent)
        assertFalse(APP_ID in recent)
    }

    @Test
    fun homeOpensItOverTheAppAndHomeOrBackClosesIt() {
        openFirstFavourite()
        for (close in listOf(KEYCODE_HOME, KEYCODE_BACK)) {
            press(KEYCODE_HOME)
            awaitPlace("the overlay") { it == Place.Start(Section.SHORTCUTS) }
            home.waitFor("the overlay's window") { home.showsAt(whole) }
            assertTrue("$APP left", Overlay.seen.covered)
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
    fun homeThenSelectSwapsWithThePreviousApp() {
        val other = home.otherApp()
        openFirstFavourite()
        DeviceDisplay.switchTo(home.context, other)
        fun swap(from: String, to: String) {
            awaitApp(from)
            home.waitFor("$to as the previous app") { HomeOverlay.previous?.let(Taskbar::appOf) == to }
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
        for (app in Overlay.seen.recent) home.sh("am force-stop $app")
        home.waitFor("the overlay") { HomeOverlay.isOpen }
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
        home.clear()
        home.waitFor("a snapshot of $APP", 5_000) { HomeOverlay.snapshot(APP) != null }
        assertNull(HomeOverlay.snapshot("no.such.app"))
    }

    @Test
    fun goingPastTheLastMenuReturnsToTheApp() {
        openFirstFavourite()
        press(KEYCODE_HOME)
        awaitPlace("the overlay") { it == Place.Start(Section.SHORTCUTS) }
        repeat(HomeOverlay.sections.size) { press(KEYCODE_DPAD_RIGHT) }
        awaitApp(APP)
    }

    @Test
    fun choosingAModeReturnsToTheApp() {
        openFirstFavourite()
        assertEquals("D-pad", HomeOverlay.pad?.current?.name)
        press(KEYCODE_HOME)
        press(KEYCODE_DPAD_LEFT)
        awaitPlace("the modes") { it == Place.Start(Section.BUTTONS) }
        press(KEYCODE_DPAD_CENTER)
        awaitApp(APP)
        home.waitFor("Navigation mode") { HomeOverlay.pad?.current?.name == "Navigation" }
        Modes.next(home.context, APP)
        assertEquals("D-pad", HomeOverlay.pad?.current?.name)
    }

    /** By the switchgear, a button beside the pad. */
    @Test
    fun aMappedVolumeButtonWorksInAnAppAndTheOverlayAndRepeats() {
        // Android 14 withholds focus from an app opened during home's animation.
        Thread.sleep(SETTLE_MS)
        openFirstFavourite()
        val context = home.context
        val button = Input.NEXT_TRACK
        fun switchgear(down: Boolean) = Switchgear.key(context, button.code, down)
        /** In silence, Android's first volume press only shows the slider. */
        fun tapTwice() = repeat(2) {
            switchgear(true)
            switchgear(false)
            Thread.sleep(700)
        }
        val audio = context.getSystemService(AudioManager::class.java)
        fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        fun awaitVolume(what: String, check: (Int) -> Boolean) = home.waitFor("$what, from ${volume()}", 5_000) { check(volume()) }
        val before = volume()
        val address = "AA:BB:CC:00:00:01"
        Mappings.identified(context, DeviceIdentity("Bike", null, null, null, address = address))
        val mapping = Mappings.add(context, address).with(button, Gesture.PRESS, Action.VOLUME_UP)
        Mappings.save(context, mapping)
        Modes.choose(context, APP, mapping.id)
        try {
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
            awaitVolume("quiet") { it == 1 }
            tapTwice()
            awaitVolume("a step up in the app") { it >= 2 }
            switchgear(true)
            awaitVolume("steps up while held") { it >= 5 }
            switchgear(false)
            press(KEYCODE_HOME)
            awaitPlace("the overlay") { it != null }
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
            awaitVolume("quiet") { it == 1 }
            tapTwice()
            awaitVolume("a step up in the overlay") { it >= 2 }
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
            HomeOverlay.place?.let(seen::add)
            seen.size > 2
        }
        key(KEYCODE_DPAD_DOWN, false)
        Thread.sleep(SETTLE_MS)
        val rested = HomeOverlay.place
        Thread.sleep(SETTLE_MS)
        assertEquals("still moving", rested, HomeOverlay.place)
    }

    @Test
    fun anAppLeftOnTheDisplayCarriesOnInTheNextSession() {
        openFirstFavourite()
        home.reconnect()
        awaitApp(APP)
        Thread.sleep(SETTLE_MS)
        assertFalse("the overlay opened over it", HomeOverlay.isOpen)
    }

    private companion object {
        const val SETTLE_MS = 1_500L
    }
}
