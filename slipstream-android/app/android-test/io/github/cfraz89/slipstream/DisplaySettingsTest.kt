package io.github.cfraz89.slipstream

import android.content.Intent
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A device's Display settings. */
@RunWith(AndroidJUnit4::class)
class DisplaySettingsTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val address = "AA:BB:CC:DD:EE:03"
    private val label = context.packageManager.run { getApplicationLabel(getApplicationInfo(APP, 0)).toString() }

    @After
    fun forget() = Devices.forget(context, address)

    private fun tap(text: String) = screen.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()

    private fun await(text: String) = screen.waitUntil(10_000) { screen.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun larger() = screen.onNodeWithContentDescription("Larger").performScrollTo().performClick()

    /** The default, and the app's. */
    private fun scales() = ScreenStream.scale(context, address) to AppOverrides.of(context, address, APP).scale

    @Test
    fun scaleChangesForOneAppOrByDefault() {
        // Else settings has the server grant permissions, which later tests go without.
        SetupActions.settingUp = true
        Devices.setEnabled(context, address, "Bench", true)
        Mappings.identified(context, DeviceIdentity("Bench", null, null, null, address = address))
        val activity = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SettingsActivity.EXTRA_DEVICE, address),
        )
        try {
            screen.onNodeWithText("Display").performClick()
            tap("Add app")
            await(label)
            tap(label)
            await("Remove $label")
            assertEquals("it doesn't start from the default's", 100 to 100, scales())
            larger()
            assertEquals(100 to 125, scales())
            tap("Default")
            larger()
            larger()
            assertEquals(150 to 125, scales())
            tap(label)
            larger()
            assertEquals("its field shows the default's", 150 to 150, scales())
            tap("Remove $label")
            screen.waitForIdle()
            screen.onNodeWithText(label).assertDoesNotExist()
            assertEquals(150 to null, scales())
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
