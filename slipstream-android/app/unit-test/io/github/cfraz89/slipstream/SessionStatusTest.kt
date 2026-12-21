package io.github.cfraz89.slipstream

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The service's status, its one copy, and what follows it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SessionStatusTest {
    private lateinit var service: SlipstreamService
    private val context get() = RuntimeEnvironment.getApplication()

    /** onCreate loads the native core, so only what status() needs. */
    @Before
    fun service() {
        service = Robolectric.buildService(SlipstreamService::class.java).get()
        fun set(name: String, value: Any) {
            SlipstreamService::class.java.getDeclaredField(name).apply { isAccessible = true }.set(service, value)
        }
        fun action(title: String) = Notification.Action.Builder(null, title, null).build()
        set("notification", Notification.Builder(service, "test"))
        set("stopAction", action("Disable"))
        set("retryAction", action("Retry"))
        set("disconnectAction", action("Disconnect"))
        set("resumeAction", action("Resume"))
        SessionStatus.current = Status(SlipstreamService.WAITING)
    }

    private fun shown(): Notification =
        shadowOf(context.getSystemService(NotificationManager::class.java)!!).allNotifications.last()

    @Test
    fun statusSetsTheOneCopy() {
        service.status("Connecting to Head Unit")
        assertEquals(Status("Connecting to Head Unit", false), SessionStatus.current)
        service.status("Couldn't connect", retryable = true)
        assertEquals(Status("Couldn't connect", true), SessionStatus.current)
    }

    @Test
    fun theTileReadsItFromPrefs() {
        service.status("Couldn't connect", retryable = true)
        val prefs = Profiles.global(context)
        assertEquals("Couldn't connect", prefs.getString("status", null))
        assertTrue(prefs.getBoolean("retryable", false))
    }

    @Test
    fun aRetryableStatusOffersRetry() {
        service.status("Couldn't connect", retryable = true)
        val notification = shown()
        assertEquals("Couldn't connect", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(listOf("Retry", "Disable"), notification.actions.map { it.title.toString() })
    }

    @Test
    fun aPlainStatusOffersOnlyDisable() {
        service.status("Connecting to Head Unit")
        val notification = shown()
        assertEquals("Connecting to Head Unit", notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(listOf("Disable"), notification.actions.map { it.title.toString() })
        assertFalse(SessionStatus.current.retryable)
    }
}
