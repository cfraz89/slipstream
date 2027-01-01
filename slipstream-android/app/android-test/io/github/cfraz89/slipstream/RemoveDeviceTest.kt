package io.github.cfraz89.slipstream

import android.Manifest
import android.content.Intent
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Removing a device from its settings. */
@RunWith(AndroidJUnit4::class)
class RemoveDeviceTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val address = "AA:BB:CC:DD:EE:01"

    @After
    fun forget() = Devices.forget(context, address)

    @Test
    fun itAsksThenLeavesTheDevicesPage() {
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.BLUETOOTH_CONNECT)
        Devices.setEnabled(context, address, "Bench", true)
        val activity = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(SettingsActivity.EXTRA_DEVICE, address),
        )
        try {
            screen.onNodeWithText("Autoconnect").assertExists()
            screen.onNodeWithContentDescription("Remove device").performClick()
            screen.onNodeWithText("Remove Bench?").assertExists()
            assertTrue(Devices.known(context, address))
            screen.onNodeWithText("Remove").performClick()
            screen.waitUntil(10_000) { !Devices.known(context, address) && activity.isFinishing }
            instrumentation.waitForIdleSync()
            assertTrue("the service started without its permissions", !SlipstreamService.running || SlipstreamMode.ready(context))
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }
}
