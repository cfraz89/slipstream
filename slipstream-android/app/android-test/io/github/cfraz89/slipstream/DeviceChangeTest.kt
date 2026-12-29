package io.github.cfraz89.slipstream

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeDash
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        home.waitFor("the dash on all of it") { home.dashOnHomeAt(Rect(0, 0, WIDTH, HEIGHT)) }
        for (panel in HomeBars.current!!.panels) home.waitFor("a bar at ${panel.rect}, unless hidden") {
            home.showsAt(panel.rect) != panel.hidden.value
        }
        assertFalse("the last dash stayed", home.showsAt(Rect(0, 0, HomeDisplay.WIDTH, HomeDisplay.HEIGHT)))
    }

    @Test
    fun theDashFitsTheNewDeviceOverAnAppLeftOpen() {
        DeviceDisplay.switchTo(home.context, HomeDisplay.APP)
        home.waitFor("${HomeDisplay.APP} in front") { Dash.front == HomeDisplay.APP && !HomeDash.isOpen }
        home.onDevice(WIDTH, HEIGHT) {
            home.waitFor("the new layout") { HomeBars.current?.view == Rect(0, 0, WIDTH, HEIGHT) }
            assertFalse("the app didn't carry on", HomeDash.isOpen)
            Dash.open(home.context)
            home.waitFor("the dash over all of it") { home.showsAt(Rect(0, 0, WIDTH, HEIGHT)) }
        }
    }

    /** Its activities', as Android names them. */
    private fun states(app: String) = home.sh("dumpsys activity activities").split("* Hist ").drop(1)
        .filter { " $app/" in it.lineSequence().first() }
        .map { it.substringAfter(" state=").substringBefore(' ') }.toSet()

    @Test
    fun theDashIsOpenOverAnAppThatEndedBetweenSessions() {
        val app = home.otherApp()
        DeviceDisplay.switchTo(home.context, app)
        home.waitFor("$app in front") { Dash.front == app && !HomeDash.isOpen }
        // It may have been stopped on the phone.
        home.waitFor("$app to resume") { states(app) == setOf("RESUMED") }
        val pid = home.sh("pidof $app").trim()
        home.onDevice(WIDTH, HEIGHT, between = {
            // Android drops an app that ends before it has saved its state.
            home.waitFor("$app to stop") { states(app) == setOf("STOPPED") }
            home.sh("su 0 kill -9 $pid")
            // Android notices a moment after the process has gone.
            home.waitFor("Android to see $app end") { "$pid:$app/" !in home.sh("dumpsys activity processes") }
        }) {
            home.waitFor("the dash over all of it") { home.showsAt(Rect(0, 0, WIDTH, HEIGHT)) }
            home.waitFor("$app under it") { Dash.front == app }
            Thread.sleep(SETTLE_MS)
            assertTrue("it closed by itself", HomeDash.isOpen)
        }
    }

    @Test
    fun theDashsMenusFitDownTheSideOfAShortDisplay() {
        val edge = Navbar.edge(home.context)
        Navbar.setEdge(home.context, Navbar.Edge.LEFT)
        try {
            home.onDevice(SHORT_WIDTH, SHORT_HEIGHT) {
                home.waitFor("the dash on all of it") { home.dashOnHomeAt(Rect(0, 0, SHORT_WIDTH, SHORT_HEIGHT)) }
            }
        } finally {
            Navbar.setEdge(home.context, edge)
        }
    }

    @Test
    fun homeComesBackWhereItsGone() {
        home.reconnectWithoutHome()
        home.waitFor("home") { home.taskVisible(HomeDisplay.LAUNCHER) && HomeDash.hosted && HomeDash.isOpen }
    }

    private companion object {
        const val SETTLE_MS = 1_500L
        const val SHORT_WIDTH = 800
        const val SHORT_HEIGHT = 480
        const val WIDTH = 800
        const val HEIGHT = 1056
    }
}
