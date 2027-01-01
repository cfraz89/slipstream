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
        builder.buildNotice(context, Notice(wording(R.string.status_waiting), hint, listOf(NoticeAction.Stop)))

    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    private fun device(name: String) = HomeDevice(name, name, DeviceIcon.BIKE, enabled = true)

    /** Those of the list, expanded. */
    @Suppress("DEPRECATION")
    private fun rows(vararg names: String) = shown(Hint.Known(names.map(::device))).bigContentView
        .apply(context, FrameLayout(context)).let { list -> (list as ViewGroup).run { (1 until childCount).map(::getChildAt) } }

    private fun View.name() = findViewById<TextView>(R.id.name).text.toString()

    @Test
    fun itNamesTheKnownDevices() {
        assertEquals("Dash, Bench", shown(Hint.Known(listOf(device("Dash"), device("Bench")))).text())
        val rows = rows("Dash", "Bench")
        assertEquals(listOf("Dash", "Bench"), rows.map { it.name() })
        rows.forEach { assertNotNull(it.findViewById<ImageView>(R.id.icon).drawable) }
    }

    @Test
    fun eachDeviceConnectsOnATap() {
        val sent = rows("Dash", "Bench").map { row ->
            assertEquals("Connect ${row.name()}", row.contentDescription)
            row.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            shadowOf(context).nextStartedService
        }
        assertEquals(setOf(SlipstreamService.ACTION_CONNECT), sent.map { it.action }.toSet())
        assertEquals(listOf("Dash", "Bench"), sent.map { it.getStringExtra(SlipstreamService.EXTRA_ADDRESS) })
    }

    @Test
    fun moreThanFitAreCounted() {
        assertEquals(listOf("A", "B", "C", "D"), rows("A", "B", "C", "D").map { it.name() })
        val rows = rows("A", "B", "C", "D", "E")
        assertEquals(listOf("A", "B", "C", "2 more"), rows.map { it.name() })
        assertFalse(rows.last().hasOnClickListeners())
        assertEquals(View.GONE, rows.last().findViewById<View>(R.id.connect).visibility)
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

    /** A session's can't be promoted with a view of its own. */
    @Test
    @Suppress("DEPRECATION")
    fun aTextTakesTheDevicesPlace() {
        shown(Hint.Known(listOf(device("Dash"))))
        fun says(text: String) = Hint.Text(Wording.Plain(text))
        for ((hint, text) in listOf(says("Connected to Dash") to "Connected to Dash", says("A\nB") to "A", null to null)) {
            val notification = shown(hint)
            assertEquals(text, notification.text())
            assertNull(notification.bigContentView)
        }
    }
}
