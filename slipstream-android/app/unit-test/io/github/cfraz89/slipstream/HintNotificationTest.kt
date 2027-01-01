package io.github.cfraz89.slipstream

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class HintNotificationTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val builder by lazy { Notification.Builder(context, "test").setSmallIcon(R.drawable.ic_sl_notify) }

    private fun shown(hint: Hint?) =
        builder.buildNotice(context, Notice(wording(R.string.status_waiting), hint, listOf(NoticeAction.STOP)))

    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    private fun device(name: String, enabled: Boolean = true) = HomeDevice(name, name, DeviceIcon.BIKE, enabled)

    @Suppress("DEPRECATION")
    private fun rows(notification: Notification) =
        (notification.bigContentView.apply(context, FrameLayout(context)) as ViewGroup).run { (0 until childCount).map(::getChildAt) }

    private fun View.name() = (findViewById<TextView>(R.id.name) ?: this as TextView).text.toString()

    @Test
    fun expandedItListsTheKnownDevicesWithTheirIconsAndMarksAutoconnect() {
        val notification = shown(Hint.Known(listOf(device("Dash"), device("Bench", enabled = false))))
        assertEquals("Dash, Bench", notification.text())
        val rows = rows(notification)
        assertEquals(listOf("Ready to connect", "Dash", "Bench"), rows.map { it.name() })
        val devices = rows.drop(1)
        devices.forEach { assertNotNull(it.findViewById<ImageView>(R.id.icon).drawable) }
        assertEquals(listOf(View.VISIBLE, View.GONE), devices.map { it.findViewById<View>(R.id.autoconnect).visibility })
    }

    @Test
    fun eachDeviceConnectsOnATap() {
        val rows = rows(shown(Hint.Known(listOf(device("Dash"), device("Bench", enabled = false))))).drop(1)
        val connected = rows.map {
            it.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            val sent = shadowOf(context).nextStartedService
            assertEquals(SlipstreamService.ACTION_CONNECT, sent.action)
            sent.getStringExtra(SlipstreamService.EXTRA_ADDRESS)
        }
        assertEquals(listOf("Dash", "Bench"), connected)
    }

    @Test
    fun moreThanFitAreCounted() {
        val rows = rows(shown(Hint.Known(('A'..'G').map { device("$it") })))
        assertEquals(listOf("A", "B", "C", "D", "3 more"), rows.drop(1).map { it.name() })
        assertFalse(rows.last().hasOnClickListeners())
    }

    @Test
    fun onlyTheConnectedNotificationRequestsPromotion() {
        SlipstreamService.createChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        builder.setOngoing(true)
        val devices = Hint.Known(listOf(device("Dash")))
        fun session(video: Session.VideoState): Notification {
            val notice = Notice.of(video, Wording.Plain("Slipstream"), Status(Wording.Plain("Dash"))) { error("No home during a session") }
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

    /** A session's can't be promoted with a view of its own. */
    @Test
    @Suppress("DEPRECATION")
    fun aTextTakesTheListsPlace() {
        shown(Hint.Known(listOf(device("Dash"))))
        fun says(text: String) = Hint.Text(Wording.Plain(text))
        for ((hint, text) in listOf(says("Connected to Dash") to "Connected to Dash", says("A\nB") to "A", null to null)) {
            val notification = shown(hint)
            assertEquals(text, notification.text())
            assertNull(notification.bigContentView)
        }
    }
}
