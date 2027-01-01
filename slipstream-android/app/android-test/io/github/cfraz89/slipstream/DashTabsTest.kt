package io.github.cfraz89.slipstream

import android.graphics.Rect
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import androidx.compose.ui.geometry.Rect as Bounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.launcher.DashKey
import io.github.cfraz89.slipstream.launcher.HomeDash
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The dash's tabs along the side of a landscape device. */
@RunWith(AndroidJUnit4::class)
class DashTabsTest {
    @get:Rule(order = 0) val home = HomeDisplay()
    @get:Rule(order = 1) val screen = createEmptyComposeRule()

    @Test
    fun theTipsShowUntilAPressAndAgainOnceItsIdle() = home.onDevice(HomeDisplay.WIDTH, HomeDisplay.HEIGHT) {
        fun awaitTips(shown: Boolean) = screen.waitUntil(5_000) { screen.onAllNodes(hasText("Move")).fetchSemanticsNodes().isNotEmpty() == shown }
        home.waitFor("the dash") { HomeDash.hosted && HomeDash.isOpen }
        awaitTips(true)
        home.press(KEYCODE_DPAD_DOWN)
        awaitTips(false)
        screen.mainClock.advanceTimeBy(10_000)
        awaitTips(true)
        HomeDash.press(DashKey.OUT)
        awaitTips(false)
        screen.mainClock.advanceTimeBy(10_000)
        awaitTips(true)
        // Unmerged, the hidden ones are there too.
        fun bounds(text: String) =
            screen.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().map { it.boundsInRoot }.maxBy { it.left }
        assertTrue("beside the menus", bounds("Move").left > bounds("Shortcuts").right)
        assertTrue("in a column", bounds("Select").top > bounds("Move").bottom)
    }

    @Test
    fun theyShowLabelsWhenTheyFitElseTheChosenOnes() {
        val edge = Navbar.edge(home.context)
        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        Navbar.setEdge(home.context, Navbar.Edge.LEFT)
        try {
            home.onDevice(HomeDisplay.WIDTH, HomeDisplay.HEIGHT) {
                val display = Rect(0, 0, HomeDisplay.WIDTH, HomeDisplay.HEIGHT)
                home.waitFor("the dash on all of it") { home.dashOnHomeAt(display) }
                fun bounds(name: String): Bounds = screen.onNode(hasText(name) and tab).fetchSemanticsNode().boundsInRoot
                val shortcuts = bounds("Shortcuts")
                val apps = bounds("Apps")
                val label = screen.onNode(hasText("Shortcuts"), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertEquals(shortcuts.center.x, apps.center.x, 1f)
                assertTrue(shortcuts.bottom <= apps.top)
                assertTrue(label.top > shortcuts.center.y)
            }
            home.onDevice(SHORT_WIDTH, SHORT_HEIGHT) {
                val display = Rect(0, 0, SHORT_WIDTH, SHORT_HEIGHT)
                home.waitFor("the dash on all of it") { home.dashOnHomeAt(display) }
                screen.onNode(hasText("Shortcuts") and tab).assertExists()
                screen.onNode(hasContentDescription("Apps") and tab).assertExists()
                screen.onNode(hasText("Apps") and tab).assertDoesNotExist()
            }
        } finally {
            Navbar.setEdge(home.context, edge)
        }
    }

    private companion object {
        const val SHORT_WIDTH = 800
        const val SHORT_HEIGHT = 480
    }
}
