package io.github.cfraz89.slipstream

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.PhoneDash
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The dash on the phone, and the remote's switchgear, whose middle button opens it when held. */
@RunWith(AndroidJUnit4::class)
class PhoneDashTest {
    @get:Rule(order = 0) val home = HomeDisplay()
    @get:Rule(order = 1) val screen = createEmptyComposeRule()

    private val context get() = home.context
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

    private fun holdMiddle() {
        button("Middle").performTouchInput { down(center) }
        home.waitFor("the dash on the phone", 5_000) { PhoneDash.isOpen }
        button("Middle").performTouchInput { up() }
        screen.waitForIdle()
    }

    @Test
    fun anAppChosenOnThePhoneOpensOnTheDevice() = onRemote {
        assertTrue(HomeDash.isOpen)
        val before = HomeDash.place
        holdMiddle()
        assertEquals("the device's moved", before, HomeDash.place)
        screen.onNodeWithText("Apps").performClick()
        home.waitFor("the apps") { runCatching { screen.onNode(hasScrollToNodeAction()).assertExists() }.isSuccess }
        screen.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(label))
        screen.onNodeWithText(label).performClick()
        assertFalse(PhoneDash.isOpen)
        home.waitFor("$APP in front") { Dash.front == APP && !HomeDash.isOpen }
    }

    @Test
    fun backAndTheLogoCloseIt() = onRemote {
        holdMiddle()
        home.waitFor("focus on the phone") { it.hasWindowFocus() }
        home.sh("input keyevent KEYCODE_BACK")
        home.waitFor("back to close it") { !PhoneDash.isOpen }
        screen.waitForIdle()
        holdMiddle()
        screen.onNodeWithContentDescription("Close").performClick()
        assertFalse(PhoneDash.isOpen)
        assertTrue(HomeDash.isOpen)
    }

    @Test
    fun theSwitchgearWorksTheDevicesDash() = onRemote {
        button("Right").performClick()
        home.waitFor("the next menu") { HomeDash.place?.section == HomeDash.sections[1] }
        button("Left").performClick()
        home.waitFor("the first menu") { HomeDash.place?.section == HomeDash.sections[0] }
        button("Middle").performClick()
        home.waitFor("$APP in front") { Dash.front == APP && !HomeDash.isOpen }
        assertFalse(PhoneDash.isOpen)
    }
}
