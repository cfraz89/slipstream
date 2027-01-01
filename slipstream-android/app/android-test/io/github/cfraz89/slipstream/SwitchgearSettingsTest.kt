package io.github.cfraz89.slipstream

import android.app.ActivityOptions
import android.content.Intent
import android.view.Display
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import io.github.cfraz89.slipstream.launcher.Gesture
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A device's Switchgear settings. */
@RunWith(AndroidJUnit4::class)
class SwitchgearSettingsTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val address = "AA:BB:CC:DD:EE:05"
    private val label = context.packageManager.run { getApplicationLabel(getApplicationInfo(APP, 0)).toString() }

    @After
    fun forget() = Devices.forget(context, address)

    private fun tap(text: String) = screen.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()

    private fun await(text: String) = screen.waitUntil(10_000) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun button(name: String) = screen.onNode(hasContentDescription(name, substring = true) and hasClickAction())

    /** The actions for [name]'s [gesture], which does [now]. */
    private fun open(name: String, gesture: String, now: String) {
        sheet(name, gesture)
        screen.onNode(hasText(gesture) and hasText(now)).performClick()
        await("Nothing")
    }

    private fun sheet(name: String, gesture: String) {
        button(name).performClick()
        await(gesture)
    }

    private fun back() = screen.onNodeWithContentDescription("Back").performClick()

    private fun does(app: String?, press: ButtonPress) =
        Mappings.used(context, address, Mappings.controls(context, address), app).action(press)

    private fun with(identity: DeviceIdentity, declared: IntArray?, test: () -> Unit) {
        // Else settings has the server grant permissions, which later tests go without.
        SetupActions.settingUp = true
        Devices.setEnabled(context, address, "Bench", true)
        Mappings.identified(context, identity)
        declared?.let { Mappings.declared(context, address, it) }
        val activity = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SettingsActivity.EXTRA_DEVICE, address),
            // Else it can open on a display left from another test.
            ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
        )
        try {
            screen.onNodeWithText("Switchgear").performClick()
            test()
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test
    fun aButtonChangesForOneAppOrByDefault() = with(DeviceIdentity("Bench", null, "FA85", null, address = address), null) {
        val up = ButtonPress(Input.UP, Gesture.PRESS)
        screen.onNode(hasText("Pad") and hasText("CFMoto pad")).assertExists()
        tap("Add app")
        await(label)
        tap(label)
        await("Remove $label")
        open("Up", "Press", "Up")
        screen.onNode(hasText("Arrows") and hasText("Up")).assertExists()
        screen.onNodeWithText("Volume up").assertDoesNotExist()
        tap("Volume and calls")
        tap("Volume and calls")
        screen.onNodeWithText("Volume up").assertDoesNotExist()
        tap("Volume and calls")
        tap("Volume up")
        assertEquals(listOf(Action.VOLUME_UP,Action.UP), listOf(APP, null).map { does(it, up) })
        screen.onNodeWithText("Custom").assertExists()

        tap("Navigation")
        assertEquals(Action.PREVIOUS, does(APP, up))
        open("Up", "Press", "Previous item")
        tap("Nothing")
        screen.onNodeWithText("Replace custom scheme?").assertExists()
        screen.onNodeWithText("Cancel").performClick()
        back()
        tap("Custom")
        assertEquals(Action.VOLUME_UP, does(APP, up))
        tap("Default")
        screen.onNodeWithText("Custom").assertDoesNotExist()
        screen.onNodeWithText("Remove custom scheme").assertDoesNotExist()
        tap(label)
        tap("Remove custom scheme")
        screen.onNodeWithText("Remove custom scheme?").assertExists()
        screen.onNodeWithText("Remove").performClick()
        screen.waitForIdle()
        screen.onNodeWithText("Custom").assertDoesNotExist()
        assertEquals(Action.UP, does(APP, up))
        tap("Remove $label")
        screen.waitForIdle()
        screen.onNodeWithText(label).assertDoesNotExist()
        assertEquals(Action.UP, does(APP, up))
    }

    @Test
    fun openDashMovesToThePressItsChosenOn() = with(DeviceIdentity("Bench", null, "FA85", null, address = address), null) {
        open("Middle", "Double press", "Back")
        tap("Open dash")
        sheet("Middle", "Double press")
        screen.onNode(hasText("Double press") and hasText("Open dash")).assertExists()
        screen.onNode(hasText("Hold") and hasText("Back")).assertExists()
        assertEquals(ButtonPress(Input.VOICE, Gesture.TWICE), Mappings.controls(context, address).dashPress)
    }

    @Test
    fun thePadIsOnlyAskedAboutWithAChoice() =
        with(DeviceIdentity("Bench", null, null, null, address = address), intArrayOf(19, 20, 21, 22, 23)) {
            screen.onNodeWithText("Scheme").assertExists()
            screen.onNodeWithText("Pad").assertDoesNotExist()
        }
}
