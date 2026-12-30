package io.github.cfraz89.slipstream

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.cfraz89.slipstream.launcher.LauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Home's devices as buttons. */
@RunWith(AndroidJUnit4::class)
class DeviceRowsTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val devices = listOf(
        HomeDevice("AA:BB:CC:DD:EE:01", "Bike", DeviceIcon.BIKE, enabled = true),
        HomeDevice("AA:BB:CC:DD:EE:02", "Car", DeviceIcon.CAR, enabled = false),
    )

    private var detected by mutableStateOf(emptySet<String>())
    private var connecting by mutableStateOf<DeviceRow.Connecting?>(null)

    @Test
    fun aDeviceIsAButtonUntilOneConnects() {
        val tapped = mutableListOf<Pair<String, DeviceAction>>()
        val edited = mutableListOf<String>()
        val activity = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ComponentActivity
        try {
            instrumentation.runOnMainSync {
                activity.setContent {
                    LauncherTheme {
                        val rows = DeviceRow.of(devices, emptyList(), detected, connecting, null)
                        DeviceRows(RemoteTones(activity), rows, { edited += it.title }) { device, action ->
                            tapped += device.title to action
                        }
                    }
                }
            }
            screen.onNodeWithText("Autoconnect").assertExists()
            screen.onNodeWithText("Bike").assertHasClickAction().performClick()
            screen.onNodeWithText("Car").performClick()
            assertEquals(listOf("Bike" to DeviceAction.CONNECT, "Car" to DeviceAction.CONNECT), tapped)
            screen.onNodeWithContentDescription("Edit Car").performClick()
            assertEquals(listOf("Car"), edited)
            assertEquals(2, tapped.size)

            screen.onNodeWithText("Nearby").assertDoesNotExist()
            detected = setOf(devices[0].address)
            screen.waitUntil(5_000) { screen.onAllNodes(hasText("Bike") and hasText("Nearby")).fetchSemanticsNodes().size == 1 }

            connecting = DeviceRow.Connecting(devices[0].address)
            screen.waitUntil(5_000) { screen.onAllNodes(hasStateDescription("Connecting")).fetchSemanticsNodes().size == 1 }
            screen.onNodeWithText("Bike").assertHasNoClickAction()
            screen.onNodeWithText("Car").assertHasNoClickAction()
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
