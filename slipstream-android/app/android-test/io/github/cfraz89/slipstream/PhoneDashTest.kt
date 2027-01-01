package io.github.cfraz89.slipstream

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.PhoneDash
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.QuickSetting
import io.github.cfraz89.slipstream.launcher.Section
import io.github.cfraz89.slipstream.launcher.Theme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The dash on the phone, and the remote's switchgear, whose middle button opens the device's when held. */
@RunWith(AndroidJUnit4::class)
class PhoneDashTest {
    @get:Rule(order = 0) val home = HomeDisplay()
    @get:Rule(order = 1) val screen = createEmptyComposeRule()

    private val context get() = home.context
    /** The Settings menu shares its name with an app. */
    private val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private lateinit var rows: List<List<RemoteControl>>
    private val label by lazy { context.packageManager.run { getApplicationLabel(getApplicationInfo(APP, 0)).toString() } }

    @Before
    fun showSwitchgear() {
        rows = RemoteControl.rows(context)
        RemoteControl.setRows(context, listOf(listOf(RemoteControl.SWITCHGEAR)))
    }

    @After
    fun restore() {
        PhoneDash.close()
        RemoteControl.setRows(context, rows)
    }

    private fun button(name: String) = screen.onNode(hasContentDescription("$name: ", substring = true))

    private fun openDash() {
        PhoneDash.open()
        screen.waitForIdle()
    }

    private fun holdMiddle(until: String, done: () -> Boolean) {
        button("Middle").performTouchInput { down(center) }
        home.waitFor(until, 5_000) { done() }
        button("Middle").performTouchInput { up() }
        screen.waitForIdle()
    }

    @Test
    fun mappingLabelsStayAsTheyWereLeft() {
        val toggle = screen.onNodeWithContentDescription("Mapping labels")
        onRemote {
            toggle.assertIsOn()
            button("Middle").assertExists()
            toggle.performClick()
            toggle.assertIsOff()
            button("Middle").assertDoesNotExist()
        }
        onRemote {
            toggle.assertIsOff()
            toggle.performClick()
            toggle.assertIsOn()
            button("Middle").assertExists()
        }
    }

    @Test
    fun anAppChosenOnThePhoneOpensOnTheDevice() = onRemote {
        assertTrue(HomeDash.isOpen)
        val before = HomeDash.place
        openDash()
        assertEquals("the device's moved", before, HomeDash.place)
        val app = hasText(label) and hasClickAction() and !tab
        screen.onNodeWithText("Apps").performClick()
        // The menu before has a list too, until it has slid away.
        screen.waitForIdle()
        home.waitFor("the apps") { runCatching { screen.onNode(hasScrollToNodeAction()).assertExists() }.isSuccess }
        screen.onNode(hasScrollToNodeAction()).performScrollToNode(app)
        screen.onNode(app).performClick()
        assertFalse(PhoneDash.isOpen)
        home.waitFor("$APP in front") { Dash.front == APP && !HomeDash.isOpen }
    }

    @Test
    fun backAndTheLogoCloseIt() = onRemote {
        openDash()
        home.waitFor("focus on the phone") { it.hasWindowFocus() }
        home.sh("input keyevent KEYCODE_BACK")
        home.waitFor("back to close it") { !PhoneDash.isOpen }
        screen.waitForIdle()
        openDash()
        screen.onNodeWithContentDescription("Close").performClick()
        assertFalse(PhoneDash.isOpen)
        assertTrue(HomeDash.isOpen)
    }

    @Test
    fun itStaysDarkInTheLightTheme() {
        try {
            PhoneTheme.show(context, Theme.LIGHT)
            onRemote {
                openDash()
                val layouts = mutableListOf<TextLayoutResult>()
                screen.onNodeWithText("Shortcuts", useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertTrue(layouts.single().layoutInput.style.color.luminance() > 0.5f)
            }
        } finally {
            PhoneTheme.giveBack(context)
        }
    }

    @Test
    fun aSettingOpensAndBackLeavesItByTouch() = onRemote {
        DeviceDisplay.switchTo(context, APP)
        home.waitFor("an app to choose buttons for") { HomeDash.front != null }
        openDash()
        screen.onNode(hasText("Settings") and tab).performClick()
        val mapping = Place.Within(Section.SETTINGS, QuickSetting.MAPPING.name)
        val title = hasContentDescription("Back") and hasText("Switchgear - ${HomeDash.front!!.label}")
        for (back in listOf({ PhoneDash.back() }, { screen.onNode(title).performClick() })) {
            home.waitFor("settings") { runCatching { screen.onNodeWithText("Scale").assertExists() }.isSuccess }
            screen.onNodeWithText("Switchgear").performClick()
            assertEquals(mapping, PhoneDash.place)
            home.waitFor("the mappings") { runCatching { screen.onNodeWithContentDescription("In use").assertExists() }.isSuccess }
            back()
            assertTrue(PhoneDash.place is Place.OnItem)
        }
        screen.waitForIdle()
        // From the middle, as the menu bar covers the list's end.
        screen.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp(startY = centerY) }
        screen.onNodeWithText("Disconnect").performClick()
        screen.onNodeWithText("Cancel").performClick()
        assertTrue(PhoneDash.isOpen)
        assertTrue(PhoneDash.place is Place.OnItem)
    }

    @Test
    fun theScalesBarFollowsItAndIsWorkedByTouch() {
        val address = home.knownDevice()
        try {
            onRemote {
                DeviceDisplay.switchTo(context, APP)
                home.waitFor("an app to scale") { HomeDash.front != null }
                openDash()
                screen.onNode(hasText("Settings") and tab).performClick()
                home.waitFor("settings") { runCatching { screen.onNodeWithText("Scale").assertExists() }.isSuccess }
                screen.onNodeWithText("Scale").performClick()
                val bar = screen.onNode(hasContentDescription("Scale") and SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
                fun awaitScale(percent: Int, label: String) = home.waitFor(label, 5_000) {
                    val shown = runCatching {
                        screen.onNodeWithText(label).assertExists()
                        bar.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current
                    }.getOrNull()
                    shown == percent.toFloat() && (AppOverrides.of(context, address, APP).scale ?: 100) == percent
                }
                awaitScale(100, "1×")
                screen.onNodeWithContentDescription("Larger").performClick()
                awaitScale(125, "1.25×")
                screen.onNodeWithContentDescription("Smaller").performClick()
                awaitScale(100, "1×")
                bar.performSemanticsAction(SemanticsActions.SetProgress) { it(200f) }
                awaitScale(200, "2×")
                assertEquals(Place.Within(Section.SETTINGS, QuickSetting.SCALE.name), PhoneDash.place)
            }
        } finally {
            AppOverrides.edit(context, address, APP) { it.copy(scale = null) }
        }
    }

    @Test
    fun theSwitchgearWorksTheDevicesDash() = onRemote {
        fun press(name: String, then: Place) {
            button(name).performClick()
            home.waitFor("$then") { HomeDash.place == then }
        }
        val (first, next) = Section.entries
        press("Left", Place.OnMenu(first))
        press("Down", Place.OnMenu(next))
        press("Up", Place.OnMenu(first))
        press("Right", Place.Start(first))
        val app = Taskbar.appOf(HomeDash.previous!!)
        button("Middle").performClick()
        home.waitFor("$app in front") { Dash.front == app && !HomeDash.isOpen && HomeDash.covered }
        holdMiddle("the device's dash") { HomeDash.isOpen }
        assertFalse(PhoneDash.isOpen)
        holdMiddle("it to close") { !HomeDash.isOpen }
        assertFalse(PhoneDash.isOpen)
    }
}
