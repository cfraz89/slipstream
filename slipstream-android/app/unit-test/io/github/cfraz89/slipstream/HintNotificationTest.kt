package io.github.cfraz89.slipstream

import android.app.Application
import android.app.Notification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    private fun shown(hint: Hint?) = builder.setHint(context, "Ready to connect", hint).build()

    private fun Notification.text() = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    private fun device(name: String, enabled: Boolean = true) = HomeDevice(name, name, DeviceIcon.BIKE, enabled)

    @Suppress("DEPRECATION")
    private fun rows(notification: Notification) =
        (notification.bigContentView.apply(context, FrameLayout(context)) as ViewGroup).run { (0 until childCount).map(::getChildAt) }

    private fun View.name() = (findViewById<TextView>(R.id.name) ?: this as TextView).text.toString()

    @Test
    fun expandedItListsTheKnownDevicesWithTheirIconsAndTheDisabledDimmed() {
        val notification = shown(Hint.Known(listOf(device("Dash"), device("Bench", enabled = false))))
        assertEquals("Dash", notification.text())
        val rows = rows(notification)
        assertEquals(listOf("Ready to connect", "Dash", "Bench"), rows.map { it.name() })
        val devices = rows.drop(1)
        devices.forEach { assertNotNull(it.findViewById<ImageView>(R.id.icon).drawable) }
        assertEquals(listOf(1f, 0.5f), devices.map { it.alpha })
    }

    @Test
    fun moreThanFitAreCounted() {
        val rows = rows(shown(Hint.Known(('A'..'G').map { device("$it") })))
        assertEquals(listOf("A", "B", "C", "D", "3 more"), rows.drop(1).map { it.name() })
    }

    /** A session's can't be promoted with a view of its own. */
    @Test
    @Suppress("DEPRECATION")
    fun aTextTakesTheListsPlace() {
        shown(Hint.Known(listOf(device("Dash"))))
        for ((hint, text) in listOf(Hint.Text("Connected to Dash") to "Connected to Dash", Hint.Text("A\nB") to "A", null to null)) {
            val notification = shown(hint)
            assertEquals(text, notification.text())
            assertNull(notification.bigContentView)
        }
    }
}
