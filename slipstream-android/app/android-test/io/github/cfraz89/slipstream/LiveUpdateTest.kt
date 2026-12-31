package io.github.cfraz89.slipstream

import android.app.Notification
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 36)
class LiveUpdateTest {
    @Test
    fun connectedNotificationQualifiesOnThisAndroidVersion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val notice = Notice.of(Session.VideoState.STREAMING, "Slipstream", Status("Connected to Dash")) {
            error("No home during a session")
        }
        val notification = Notification.Builder(context, SlipstreamService.CHANNEL)
            .setSmallIcon(R.drawable.ic_sl_notify)
            .setOngoing(true)
            .buildNotice(context, notice)
        assertTrue(NotificationCompat.isRequestPromotedOngoing(notification))
        assertTrue(notification.hasPromotableCharacteristics())
    }
}
