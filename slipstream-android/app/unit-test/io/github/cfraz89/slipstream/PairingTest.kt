package io.github.cfraz89.slipstream

import android.app.Application
import android.app.NotificationManager
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The steps reachable without pairing for real; pairing itself needs wireless debugging. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PairingTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun awaitingTheReaderBeginsOnceItRuns() {
        Pairing.awaitReader()
        assertEquals(Pairing.Step.AWAITING_READER, Pairing.step)
        assertTrue(Pairing.beginWhenReading)
        assertFalse(Pairing.waiting)
        assertFalse(Pairing.busy)
    }

    @Test
    fun beginningWaitsForACode() {
        val attempt = Pairing.attempt
        Pairing.begin(context)
        assertEquals(Pairing.Step.AWAITING_CODE, Pairing.step)
        assertTrue(Pairing.waiting)
        assertFalse(Pairing.busy)
        assertFalse(Pairing.beginWhenReading)
        assertEquals(attempt + 1, Pairing.attempt)
    }

    @Test
    fun beginningAsksForTheCodeAndOpensWirelessDebugging() {
        Pairing.begin(context)
        val notification = shadowOf(context.getSystemService(NotificationManager::class.java)!!).allNotifications.last()
        assertEquals(listOf("Enter code"), notification.actions.map { it.title.toString() })
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, shadowOf(context).nextStartedActivity.action)
    }

    @Test
    fun beginningAfterTheReaderLeavesAwaitingIt() {
        Pairing.awaitReader()
        Pairing.begin(context)
        assertFalse(Pairing.beginWhenReading)
    }
}
