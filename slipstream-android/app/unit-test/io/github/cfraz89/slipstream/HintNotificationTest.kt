package io.github.cfraz89.slipstream

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class HintNotificationTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val builder by lazy { Notification.Builder(context, "test").setSmallIcon(R.drawable.ic_sl_notify) }

    private fun shown(hint: Hint?) =
        builder.buildNotice(context, Notice(wording(R.string.status_waiting), hint, listOf(NoticeAction.Stop)))

    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    private fun Notification.expanded() = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()

    private fun device(name: String) = HomeDevice(name, name, DeviceIcon.BIKE, enabled = true)

    @Test
    fun itNamesTheKnownDevicesOneUnderAnotherExpanded() {
        val several = shown(Hint.Known(listOf(device("Dash"), device("Bench"))))
        assertEquals("Dash, Bench", several.text())
        assertEquals("Dash\nBench", several.expanded())
        val one = shown(Hint.Known(listOf(device("Dash"))))
        assertEquals("Dash", one.text())
        assertNull(one.extras.getString(Notification.EXTRA_TEMPLATE))
    }

    @Test
    fun itSaysWhichWasDisconnectedOverTheDevices() {
        val notification = shown(Hint.Known(listOf(device("Dash"), device("Bench")), disconnected = "Dash"))
        assertEquals("Disconnected from Dash", notification.text())
        assertEquals("Dash\nBench", notification.expanded())
    }

    @Test
    @Suppress("DEPRECATION")
    fun itOnlyUsesAndroidsLayouts() {
        for (hint in listOf(Hint.Known(listOf(device("Dash"), device("Bench"))), Hint.Text(Wording.Plain("A\nB")), null)) {
            val notification = shown(hint)
            assertNull(notification.contentView)
            assertNull(notification.bigContentView)
            assertNull(notification.headsUpContentView)
        }
    }

    @Test
    fun onlyTheConnectedNotificationRequestsPromotion() {
        SlipstreamService.createChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        builder.setOngoing(true)
        val devices = Hint.Known(listOf(device("Dash")))
        fun session(video: Session.VideoState): Notification {
            val notice = Notice.of(video, Wording.Plain("Slipstream"), Status(Wording.Plain("Dash")), device("Dash")) { error("No home") }
            return builder.buildNotice(context, notice)
        }
        assertFalse(NotificationCompat.isRequestPromotedOngoing(shown(devices)))
        assertFalse(NotificationCompat.isRequestPromotedOngoing(session(Session.VideoState.NOT_STARTED)))
        val connected = session(Session.VideoState.STREAMING)
        assertTrue(NotificationCompat.isRequestPromotedOngoing(connected))
        assertTrue(connected.hasPromotableCharacteristics())
        val ride = manager.getNotificationChannel(connected.channelId)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, ride.importance)
        assertNull(ride.sound)
        assertFalse(ride.shouldVibrate())
        val ended = session(Session.VideoState.ENDED)
        assertFalse(NotificationCompat.isRequestPromotedOngoing(ended))
        assertEquals(SlipstreamService.CHANNEL, ended.channelId)
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel(ended.channelId).importance)
        assertFalse(NotificationCompat.isRequestPromotedOngoing(shown(devices)))
    }

    @Test
    fun aTextTakesTheDevicesPlace() {
        shown(Hint.Known(listOf(device("Dash"), device("Bench"))))
        assertEquals("A" to "A\nB", shown(Hint.Text(Wording.Plain("A\nB"))).run { text() to expanded() })
        assertEquals("Connected to Dash", shown(Hint.Text(Wording.Plain("Connected to Dash"))).text())
        assertNull(shown(null).text())
    }
}
