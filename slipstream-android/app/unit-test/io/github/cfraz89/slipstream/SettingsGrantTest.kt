package io.github.cfraz89.slipstream

import android.Manifest
import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SettingsGrantTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun pass(seconds: Long) = ShadowLooper.idleMainLooper(seconds, TimeUnit.SECONDS)

    @Test
    fun aRefusedGrantIsTriedAgainUntilItTakes() {
        var tries = 0
        pass(60)
        assertTrue(ServerStarter.settingsRefused(context) { tries++ })
        pass(5)
        assertTrue(ServerStarter.settingsRefused(context) { tries++ })
        assertEquals(1, tries)

        pass(60)
        assertFalse(
            ServerStarter.settingsRefused(context) {
                tries++
                shadowOf(context).grantPermissions(Manifest.permission.WRITE_SECURE_SETTINGS)
            },
        )
        pass(60)
        assertFalse(ServerStarter.settingsRefused(context) { tries++ })
        assertEquals(2, tries)
    }
}
