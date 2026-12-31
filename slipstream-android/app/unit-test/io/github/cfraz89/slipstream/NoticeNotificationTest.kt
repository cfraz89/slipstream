package io.github.cfraz89.slipstream

import android.app.Application
import android.app.Notification
import androidx.core.app.NotificationCompat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class NoticeNotificationTest {
    @Test
    fun onlyTheConnectedNotificationRequestsPromotion() {
        val builder = Notification.Builder(RuntimeEnvironment.getApplication(), "test")
            .setSmallIcon(R.drawable.ic_sl_notify)
            .setOngoing(true)
        val idle = Notice("Ready to connect", "Dash\nBench", listOf(NoticeAction.STOP))
        fun session(video: Session.VideoState): Notification {
            val notice = Notice.of(video, "Slipstream", Status("Dash")) { error("No home during a session") }
            return builder.buildNotice(notice)
        }
        assertFalse(NotificationCompat.isRequestPromotedOngoing(builder.buildNotice(idle)))
        assertFalse(NotificationCompat.isRequestPromotedOngoing(session(Session.VideoState.NOT_STARTED)))
        val connected = session(Session.VideoState.STREAMING)
        assertTrue(NotificationCompat.isRequestPromotedOngoing(connected))
        assertTrue(connected.hasPromotableCharacteristics())
        assertFalse(NotificationCompat.isRequestPromotedOngoing(session(Session.VideoState.ENDED)))
        assertFalse(NotificationCompat.isRequestPromotedOngoing(builder.buildNotice(idle)))
    }
}
