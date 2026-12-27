package io.github.cfraz89.slipstream

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeOverlay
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

    private companion object {
        const val WIDTH = 800
        const val HEIGHT = 1056
    }
}
