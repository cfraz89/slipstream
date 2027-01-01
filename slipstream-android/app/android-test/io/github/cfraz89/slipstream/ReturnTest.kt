package io.github.cfraz89.slipstream

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Leaving the app and coming back. */
@RunWith(AndroidJUnit4::class)
class ReturnTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun waitFor(what: String, check: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 20_000
        while (!check()) {
            assertTrue("no $what", SystemClock.uptimeMillis() < end)
            Thread.sleep(50)
        }
    }

    private fun settingsReopenedBy(intent: Intent) {
        val home = instrumentation.startActivitySync(PhoneRemoteActivity.openIntent(context))
        var settings: Activity? = null
        try {
            val monitor = instrumentation.addMonitor(SettingsActivity::class.java.name, null, false)
            instrumentation.runOnMainSync { home.startActivity(Intent(home, SettingsActivity::class.java)) }
            val opened = checkNotNull(monitor.waitForActivityWithTimeout(20_000)) { "settings didn't open" }
            settings = opened
            waitFor("settings") { opened.hasWindowFocus() }
            context.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            waitFor("phone's home") { !opened.hasWindowFocus() }
            context.startActivity(intent)
            waitFor("return") { opened.isFinishing || opened.hasWindowFocus() || home.hasWindowFocus() }
            assertFalse("settings closed", opened.isFinishing)
            assertTrue("settings covered", opened.hasWindowFocus())
        } finally {
            instrumentation.runOnMainSync {
                settings?.finish()
                home.finish()
            }
        }
    }

    @Test
    fun theIconReturnsToSettings() =
        settingsReopenedBy(checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName)))

    @Test
    fun theNotificationReturnsToSettings() = settingsReopenedBy(PhoneRemoteActivity.openIntent(context))
}
