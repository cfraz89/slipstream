package io.github.cfraz89.slipstream

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeOverlay
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A session on a portrait device after a landscape one's, on the same display. */
@RunWith(AndroidJUnit4::class)
class DeviceChangeTest {
    @get:Rule val home = HomeDisplay()

    @Test
    fun onlyTheNewLayoutsWindowsShow() = home.onDevice(WIDTH, HEIGHT) {
        home.waitFor("home laid out") { HomeBars.current?.view == Rect(0, 0, WIDTH, HEIGHT) && home.bounds(APP_ID)?.width() == WIDTH }
        home.waitFor("the overlay over all of it") { home.showsAt(Rect(0, 0, WIDTH, HEIGHT)) }
        for (panel in HomeBars.current!!.panels) home.waitFor("a bar at ${panel.rect}, unless hidden") {
            home.showsAt(panel.rect) != panel.hidden.value
        }
        assertFalse("the last overlay stayed", home.showsAt(Rect(0, 0, HomeDisplay.WIDTH, HomeDisplay.HEIGHT)))
    }

    @Test
    fun theOverlayFitsTheNewDeviceOverAnAppLeftOpen() {
        DeviceDisplay.switchTo(home.context, HomeDisplay.APP)
        home.waitFor("${HomeDisplay.APP} in front") { Overlay.front == HomeDisplay.APP && !HomeOverlay.isOpen }
        home.onDevice(WIDTH, HEIGHT) {
            home.waitFor("the new layout") { HomeBars.current?.view == Rect(0, 0, WIDTH, HEIGHT) }
            assertFalse("the app didn't carry on", HomeOverlay.isOpen)
            Overlay.open(home.context)
            home.waitFor("the overlay over all of it") { home.showsAt(Rect(0, 0, WIDTH, HEIGHT)) }
        }
    }

    @Test
    fun theOverlaysMenusFitDownTheSideOfAShortDisplay() {
        val edge = Navbar.edge(home.context)
        Navbar.setEdge(home.context, Navbar.Edge.LEFT)
        try {
            home.onDevice(SHORT_WIDTH, SHORT_HEIGHT) {
                home.waitFor("the overlay over all of it") { home.showsAt(Rect(0, 0, SHORT_WIDTH, SHORT_HEIGHT)) }
                assertEquals("not every menu shows", Section.entries, HomeOverlay.sections)
            }
        } finally {
            Navbar.setEdge(home.context, edge)
        }
    }

    @Test
    fun homeComesBackWhereItsGone() {
        home.reconnectWithoutHome()
        home.waitFor("home") { home.taskVisible(HomeDisplay.LAUNCHER) && HomeOverlay.hosted && HomeOverlay.isOpen }
    }

    private companion object {
        const val SHORT_WIDTH = 800
        const val SHORT_HEIGHT = 480
        const val WIDTH = 800
        const val HEIGHT = 1056
    }
}
