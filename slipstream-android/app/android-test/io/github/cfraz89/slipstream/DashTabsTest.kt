package io.github.cfraz89.slipstream

import android.graphics.Rect
import androidx.compose.ui.geometry.Rect as Bounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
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
    fun theyShowLabelsWhenTheyFit() {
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
                screen.onNode(hasContentDescription("Shortcuts") and tab).assertExists()
                screen.onNode(hasText("Shortcuts") and tab).assertDoesNotExist()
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
