package io.github.cfraz89.slipstream

import android.content.Intent
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A device's Sound setting. */
@RunWith(AndroidJUnit4::class)
class SoundOutputTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val settings = Profiles.global(context)
    private val before = settings.getString(DEVICES, null)

    @Before
    fun listDevice() {
        Devices.seen(context, ADDRESS, "Test device")
        // Or the page's profile previews take the other tests' display.
        instrumentation.runOnMainSync { PhoneRemoteActivity.connected = true }
    }

    @After
    fun restore() {
        instrumentation.runOnMainSync { PhoneRemoteActivity.connected = false }
        settings.edit().putString(DEVICES, before).commit()
    }

    @Test
    fun theDeviceUntilThePhoneIsPicked() {
        val page = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_DEVICE, ADDRESS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        try {
            screen.waitUntil(20_000) { runCatching { screen.onNodeWithText("Sound").assertExists() }.isSuccess }
            screen.onNodeWithText("Device").performScrollTo().assertIsOn()
            assertEquals(SoundOutput.DEVICE, Devices.sound(context, ADDRESS))
            screen.onNodeWithText("Phone").performClick().assertIsOn()
            assertEquals(SoundOutput.PHONE, Devices.sound(context, ADDRESS))
            screen.onNodeWithText("Device").performClick().assertIsOn()
            assertEquals(SoundOutput.DEVICE, Devices.sound(context, ADDRESS))
        } finally {
            instrumentation.runOnMainSync { page.finish() }
        }
    }

    private companion object {
        const val DEVICES = "devices"
        const val ADDRESS = "02:00:00:00:00:01"
    }
}
