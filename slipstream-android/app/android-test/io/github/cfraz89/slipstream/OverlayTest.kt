package io.github.cfraz89.slipstream

import android.graphics.Rect
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_HOME
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import io.github.cfraz89.slipstream.HomeDisplay.Companion.HEIGHT
import io.github.cfraz89.slipstream.HomeDisplay.Companion.WIDTH
import io.github.cfraz89.slipstream.launcher.AppRepository
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeOverlay
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        press(KEYCODE_DPAD_RIGHT)
        awaitPlace("the first favourite") { it is Place.OnItem && it.section == Section.APPS && it.index == 0 }
        press(KEYCODE_DPAD_RIGHT)
        awaitApp(APP)
    }

    @Test
    fun itShowsOverTheWholeDisplayWithNoApp() {
        home.waitFor("the overlay's window") { home.showsAt(whole) }
        assertEquals(Place.OnSection(Section.APPS), HomeOverlay.place)
        press(KEYCODE_DPAD_LEFT)
        Thread.sleep(SETTLE_MS)
        assertTrue("left closed it with no app behind", HomeOverlay.isOpen)
    }

    @Test
    fun rightTwiceOpensTheFirstFavouriteBetweenTheBars() {
        openFirstFavourite()
        val (navbar, status) = HomeBars.current!!.panels.map { it.flat!! }
        home.waitFor("$APP filling the display between the bars") { home.bounds(APP) == Rect(0, status.bottom, WIDTH, navbar.top) }
        home.waitFor("the overlay's window to go") { !home.showsAt(whole) }
        val recent = Shell.recentApps()
        assertTrue(APP in recent)
        assertFalse(APP_ID in recent)
    }

    @Test
    fun itOpensOverTheAppAndLeftClosesIt() {
        openFirstFavourite()
        press(KEYCODE_HOME)
        awaitPlace("the overlay") { it == Place.OnSection(Section.APPS) }
        home.waitFor("the overlay's window") { home.showsAt(whole) }
        assertTrue("$APP left", Shell.coversHome())
        press(KEYCODE_DPAD_LEFT)
        awaitApp(APP)
    }

    @Test
    fun homeTwiceSwapsWithThePreviousApp() {
        val installed = AppRepository.launchableApps(home.context).map { it.component.packageName }
        val other = SWAPS.first { it in installed }
        openFirstFavourite()
        DeviceDisplay.switchTo(home.context, other)
        awaitApp(other)
        repeat(2) { press(KEYCODE_HOME) }
        awaitApp(APP)
        home.waitFor("$other as the previous app") { HomeOverlay.previous?.entry == other }
        repeat(2) { press(KEYCODE_HOME) }
        awaitApp(other)
    }

    @Test
    fun itReturnsWhenTheAppCloses() {
        openFirstFavourite()
        for (app in Shell.recentApps()) home.sh("am force-stop $app")
        home.waitFor("the overlay") { HomeOverlay.isOpen }
    }

    @Test
    fun sectionsWrapAndAHeldArrowRepeats() {
        press(KEYCODE_DPAD_UP)
        awaitPlace("the last section") { it?.section == Section.ALL_APPS }
        press(KEYCODE_DPAD_DOWN)
        awaitPlace("the first section") { it?.section == Section.APPS }
        key(KEYCODE_DPAD_DOWN, true)
        val seen = mutableSetOf<Section>()
        home.waitFor("every section", 5_000) {
            HomeOverlay.place?.section?.let(seen::add)
            seen.size == Section.entries.size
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
        /** On every emulator image, one or another. */
        val SWAPS = listOf(
            "com.google.android.deskclock", "com.google.android.contacts", "com.android.contacts", "com.android.camera2",
            "com.google.android.calendar",
        )
    }
}
