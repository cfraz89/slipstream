package io.github.cfraz89.slipstream

import android.app.Notification
import androidx.core.app.NotificationCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 36)
class LiveUpdateTest {
    @Test
    fun connectedNotificationQualifiesOnThisAndroidVersion() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val builder = Notification.Builder(context, SlipstreamService.CHANNEL)
            .setSmallIcon(R.drawable.ic_sl_notify)
            .setOngoing(true)
        fun showing(screen: RideScreen): Notification {
            val notice = Notice.of(
                Session.VideoState.STREAMING, Wording.Plain("Slipstream"), Status(wording(R.string.status_in_use, "Dash")), screen,
                { Taskbar.label(context, it) },
            ) { error("No home during a session") }
            val notification = builder.buildNotice(context, notice)
            assertTrue(NotificationCompat.isRequestPromotedOngoing(notification))
            assertTrue(notification.hasPromotableCharacteristics())
            return notification
        }
        val settings = "com.android.settings"
        val app = showing(RideScreen.App(settings))
        assertEquals("In ${Taskbar.label(context, settings)}", app.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertNotNull(app.getLargeIcon())
        val dashboard = showing(RideScreen.Dashboard)
        assertEquals("In dashboard", dashboard.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertNull(dashboard.getLargeIcon())
    }
}
