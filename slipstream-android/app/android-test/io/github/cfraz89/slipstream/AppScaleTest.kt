package io.github.cfraz89.slipstream

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import io.github.cfraz89.slipstream.HomeDisplay.Companion.DPI
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The device's scale, and apps' own, on its display. */
@RunWith(AndroidJUnit4::class)
class AppScaleTest {
    @get:Rule val home = HomeDisplay(withBars = false)

    private lateinit var address: String

    @Before
    fun device() {
        address = home.knownDevice()
    }

    @After
    fun unscale() {
        scale(null)
        home.waitFor("the app at no scale") { home.density(APP).let { it == null || it != LARGER } }
    }

    private fun scale(percent: Int?) = AppOverrides.edit(home.context, address, APP) { it.copy(scale = percent) }

    private fun displayOf(app: String): Int? = home.sh("am stack list").split("RootTask id=").drop(1)
        .firstOrNull { " $app/" in it }?.substringAfter("displayId=")?.substringBefore(' ')?.toInt()

    /** The device's display's, by home on it; null between two. */
    private fun displays(): Int? {
        val display = Shell.displayId ?: return null
        return home.sh("am stack list").substringAfter("displayId=$display ", "").let { DPI.find(it)?.groupValues?.get(1)?.toInt() }
    }

    @Test
    fun anAppKeepsItsScaleOnTheDisplayAlone() {
        val phones = home.sh("wm density").trim().substringAfterLast(' ').toInt()
        val from = SystemClock.uptimeMillis()
        scale(150)
        DeviceDisplay.switchTo(home.context, APP)
        home.waitFor("the app at its scale") { home.density(APP) == LARGER }
        assertTrue("it didn't wait for more", SystemClock.uptimeMillis() - from >= DeviceScale.LIVE_SETTLE_MS)
        assertEquals("home's changed too", HomeDisplay.DENSITY, home.density(APP_ID))

        home.reconnect()
        assertEquals("it changed between sessions", LARGER, home.density(APP))

        home.sh("am start --display 0 -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${home.launcher(APP).flattenToString()}")
        home.waitFor("the app on the phone") { displayOf(APP) == 0 }
        home.waitFor("the phone's scale") { home.density(APP) == phones }

        DeviceDisplay.switchTo(home.context, APP)
        home.waitFor("the app back at its scale") { displayOf(APP) != 0 && home.density(APP) == LARGER }
        scale(null)
        home.waitFor("the display's scale") { home.density(APP) == HomeDisplay.DENSITY }
    }

    @Test
    fun theDevicesChangesOnceTheLastStepHasSettled() {
        try {
            Profiles.connecting(home.context, address, null)
            home.inSession(address) {
                home.waitFor("the display") { displays() == HomeDisplay.DENSITY }
                DeviceScale.change(home.context, address, 125)
                Thread.sleep(DeviceScale.LIVE_SETTLE_MS / 2)
                DeviceScale.change(home.context, address, 150)
                val stepped = SystemClock.uptimeMillis()
                val seen = mutableSetOf<Int?>()
                home.waitFor("the display at its new scale") { displays().also(seen::add) == LARGER }
                assertTrue("it didn't wait for more", SystemClock.uptimeMillis() - stepped >= DeviceScale.LIVE_SETTLE_MS)
                assertTrue("each step changed it: $seen", seen.filterNotNull().all { it == HomeDisplay.DENSITY || it == LARGER })
            }
        } finally {
            Profiles.disconnected(home.context)
            DevicePrefs.put(home.context, address, ScreenStream.KEY_SCALE, null)
        }
    }

    private companion object {
        const val LARGER = HomeDisplay.DENSITY * 3 / 2
    }
}
