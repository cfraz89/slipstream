package io.github.cfraz89.slipstream

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AccessoryWifiTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val phone = HomeDisplay()
    private val handler = Handler(Looper.getMainLooper())
    private val wifi = AccessoryWifi(phone.context, handler)
    private val shellMaySwitch = Build.VERSION.SDK_INT !in 33..34

    private class Outcome : AccessoryWifi.Result {
        val told = CompletableFuture<String>()
        @Volatile var mac: String? = null
            private set

        override fun joined(iface: String, mac: String?) {
            this.mac = mac
            told.complete("joined")
        }

        override fun failed(reason: String) {
            told.complete(reason)
        }
    }

    @Before
    fun setUp() = phone.startServer()

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { wifi.leave() }
        shellDone()
    }

    @Test
    fun joinsWhetherOrNotTheShellMaySwitch() {
        if (!shellMaySwitch) assertFalse(Shell.joinPrimary(EMULATORS))
        assertEquals("joined", join(EMULATORS))
        assertEquals(shellMaySwitch, wifi.primary)
    }

    @Test
    fun thePhonesAddressOutlastsTheServer() {
        val with = Outcome()
        assertEquals("joined", join(EMULATORS, with))
        assertEquals(AddressReading.REAL, AddressReading.of(with.mac))
        instrumentation.runOnMainSync { wifi.leave() }
        shellDone()

        phone.sh("pkill -f 'slipstream-serve[r]'")
        phone.waitFor("the server to stop") { !Shell.available() }
        val without = Outcome()
        assertEquals("joined", join(EMULATORS, without))
        assertEquals(with.mac, without.mac)
    }

    @Test
    fun aSessionPicksUpTheEarlyJoin() {
        assumeTrue(shellMaySwitch)
        early(EMULATORS)
        phone.waitFor("the early join", timeoutMs = 40_000) { wifi.primary }
        assertEquals("joined", join(EMULATORS))
    }

    @Test
    fun aNewLinkJoinsAfresh() {
        assumeTrue(shellMaySwitch)
        early(EMULATORS)
        phone.waitFor("the early join", timeoutMs = 40_000) { wifi.primary }
        early(EMULATORS)
        assertFalse(wifi.primary)
        assertEquals("joined", join(EMULATORS))
    }

    @Test
    fun aSessionGetsTheWholeTimeToJoin() {
        assumeTrue(shellMaySwitch)
        early(MISSING)
        SystemClock.sleep(10_000)
        val from = SystemClock.uptimeMillis()
        assertNotEquals("joined", join(MISSING))
        assertTrue(SystemClock.uptimeMillis() - from > 28_000)
    }

    @Test
    fun otherDetailsReplaceTheEarlyJoinAtOnce() {
        assumeTrue(shellMaySwitch)
        early(MISSING)
        SystemClock.sleep(2_000)
        val from = SystemClock.uptimeMillis()
        assertEquals("joined", join(EMULATORS))
        assertTrue(SystemClock.uptimeMillis() - from < 25_000)
    }

    @Test
    fun anUnclaimedJoinEndsPromptly() {
        assumeTrue(shellMaySwitch)
        early(MISSING)
        SystemClock.sleep(2_000)
        instrumentation.runOnMainSync { wifi.leaveUnclaimed() }
        shellDone()
        assertFalse(wifi.primary)
    }

    @Test
    fun aClaimedJoinOutlastsAnotherSessionsEnd() {
        assumeTrue(shellMaySwitch)
        val first = Outcome()
        instrumentation.runOnMainSync { wifi.join(EMULATORS, null, first) }
        assertEquals("joined", first.told.get(40, TimeUnit.SECONDS))
        assertEquals("joined", join(EMULATORS))
        instrumentation.runOnMainSync {
            wifi.leave(first)
            wifi.leaveUnclaimed()
        }
        assertTrue(wifi.primary)
    }

    private fun early(details: WifiDetails) = instrumentation.runOnMainSync { wifi.joinEarly(details) }

    private fun join(details: WifiDetails, outcome: Outcome = Outcome()): String {
        handler.post { wifi.join(details, null, outcome) }
        phone.waitFor("the join", timeoutMs = 40_000) {
            approve()
            outcome.told.isDone
        }
        return outcome.told.get()
    }

    /** Within what an abandoned join takes to switch back. */
    private fun shellDone() {
        val done = CompletableFuture<Unit>()
        AccessoryWifi.afterShell { done.complete(Unit) }
        done.get(10, TimeUnit.SECONDS)
    }

    private fun approve() {
        val dialog = instrumentation.uiAutomation.rootInActiveWindow ?: return
        val buttons = try {
            dialog.findAccessibilityNodeInfosByViewId("android:id/button1")
        } catch (_: NullPointerException) {
            // Android 13's debuggable builds throw where the window closes during the search.
            return
        }
        buttons.firstOrNull { it.isEnabled }?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private companion object {
        val EMULATORS = WifiDetails("AndroidWifi", null)
        val MISSING = WifiDetails("Nowhere", "password")
    }
}
