package io.github.cfraz89.slipstream

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import io.github.cfraz89.slipstream.HomeDisplay.Companion.HEIGHT
import io.github.cfraz89.slipstream.HomeDisplay.Companion.WIDTH
import io.github.cfraz89.slipstream.launcher.DashKey
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.QuickSetting
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An app's Switchgear page on the device. */
@RunWith(AndroidJUnit4::class)
class ModesPageTest {
    @get:Rule(order = 0) val home = HomeDisplay()
    @get:Rule(order = 1) val screen = createEmptyComposeRule()

    private fun openPage() {
        DeviceDisplay.switchTo(home.context, APP)
        home.waitFor("$APP in front") { Dash.front == APP && !HomeDash.isOpen && HomeDash.covered }
        HomeDash.open()
        home.openMenu(Section.SETTINGS)
        HomeDash.press(DashKey.IN)
        assertEquals(Place.Within(Section.SETTINGS, QuickSetting.MAPPING.name), HomeDash.place)
    }

    private fun awaitDrawing(up: String) {
        home.waitFor("Up to be $up, alone", 10_000) {
            // The name of an app's mode goes after a delay, on the rule's clock.
            screen.mainClock.advanceTimeBy(1_000)
            // It throws until something has been drawn.
            HomeDash.named == null && runCatching {
                screen.onAllNodes(hasContentDescription("Up: ", substring = true)).fetchSemanticsNodes()
                    .map { it.config[SemanticsProperties.ContentDescription].first() }
            }.getOrNull() == listOf("Up: $up")
        }
        screen.waitForIdle()
    }

    /** Each text on the page, with those it's drawn over. */
    private fun overlaps(): List<Pair<String, String>> {
        val texts = screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true).fetchSemanticsNodes()
            .map { it.config[SemanticsProperties.Text].joinToString() to it.boundsInWindow }.filter { !it.second.isEmpty }
        return texts.flatMapIndexed { i, (text, at) ->
            texts.drop(i + 1).filter { (_, other) -> at.deflate(1f).overlaps(other.deflate(1f)) }.map { text to it.first }
        }
    }

    /** The screen rule only sees what's drawn in a session started under it. */
    private fun theDrawingFollowsTheHighlight(model: String?, width: Int = WIDTH, height: Int = HEIGHT) {
        val context = home.context
        val prefs = Profiles.global(context)
        val before = prefs.getString(LAST, null)
        Mappings.identified(context, DeviceIdentity(null, null, model, null, address = "AA:BB:CC:00:00:85"))
        try {
            home.onDevice(width, height) {
                openPage()
                awaitDrawing("Up")
                assertEquals(emptyList<Any>(), overlaps())
                HomeDash.press(DashKey.DOWN)
                awaitDrawing("Previous item")
                assertEquals(emptyList<Any>(), overlaps())
                assertEquals("it's only highlighted", 0, HomeDash.pad?.index)
            }
        } finally {
            prefs.edit().putString(LAST, before).commit()
            Mappings.forget(context, "AA:BB:CC:00:00:85")
            Dash.readControls(context)
        }
    }

    @Test
    fun theDrawingFollowsTheHighlightWithNoLabelsOverlapping() = theDrawingFollowsTheHighlight(model = null)

    /** Its middle button has the most to say. */
    @Test
    fun theCfmotosLabelsDontOverlap() = theDrawingFollowsTheHighlight("FA85")

    @Test
    fun theCfmotosLabelsFitASmallDevice() = theDrawingFollowsTheHighlight("FA85", 800, 480)

    private companion object {
        const val LAST = "switchgear_last_unit"
    }
}
