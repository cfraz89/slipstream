package io.github.cfraz89.slipstream

import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.DOCKED
import io.github.cfraz89.slipstream.HomeDisplay.Companion.WIDTH
import io.github.cfraz89.slipstream.launcher.AllAppsActivity
import io.github.cfraz89.slipstream.launcher.HomeBars
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An app docked beside a widget. */
@RunWith(AndroidJUnit4::class)
class DockTest {
    @get:Rule val home = HomeDisplay()

    @Test
    fun theDockedAppOpensInItsPane() {
        home.awaitDocked()
        assertTrue("covers home", !Shell.coversHome())
    }

    @Test
    fun theDockedAppClosedWithBackReopensInItsPane() {
        val docked = home.awaitDocked()
        Shell.keysTo(DOCKED)
        // Settings may have a page open over its first.
        var nextBack = 0L
        home.waitFor("$DOCKED to close") {
            val closed = home.bounds(DOCKED) == null
            if (!closed && SystemClock.uptimeMillis() >= nextBack) {
                Shell.active!!.key(KeyEvent.KEYCODE_BACK, true, 0)
                Shell.active!!.key(KeyEvent.KEYCODE_BACK, false, 0)
                nextBack = SystemClock.uptimeMillis() + BACK_GAP_MS
            }
            closed
        }
        Shell.keysTo(null)
        home.waitFor("$DOCKED to reopen", REOPEN_WAIT_MS) { home.bounds(DOCKED) != null }
        assertEquals(docked, home.awaitDocked())
    }

    @Test
    fun switchingToItFromTheTaskbarMakesItFullscreen() {
        home.awaitDocked()
        DeviceDisplay.switchTo(home.context, DOCKED)
        home.waitFor("$DOCKED fullscreen") { home.bounds(DOCKED)?.let { it.width() > WIDTH / 2 } == true }
        home.waitFor("home covered") { Shell.coversHome() && HomeBars.current?.covered?.value == true }
        val recent = Shell.recentApps()
        assertTrue(DOCKED in recent)
        assertTrue(APP_ID !in recent)
        DeviceDisplay.allApps()
        home.waitFor("drawer over $DOCKED") {
            (HomeBars.drawerOpen || AllAppsActivity.isShowing) && Shell.coversHome()
        }
        DeviceDisplay.allApps()
        home.waitFor("drawer closed over $DOCKED") {
            !HomeBars.drawerOpen &&
                !home.taskVisible("${APP_ID}/${APP_ID}.launcher.AllAppsActivity") &&
                Shell.coversHome()
        }
    }

    private companion object {
        /** DisplayService's reopen gap, and then some. */
        const val REOPEN_WAIT_MS = 20_000L
        const val BACK_GAP_MS = 3_000L
    }
}
