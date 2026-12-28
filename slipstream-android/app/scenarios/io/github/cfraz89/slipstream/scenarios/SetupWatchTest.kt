package io.github.cfraz89.slipstream.scenarios

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import io.github.cfraz89.slipstream.scenarios.Device.PKG
import io.github.cfraz89.slipstream.scenarios.Device.SERVER_ISSUES
import io.github.cfraz89.slipstream.scenarios.Device.awaitGone
import io.github.cfraz89.slipstream.scenarios.Device.awaitLog
import io.github.cfraz89.slipstream.scenarios.Device.awaitText
import io.github.cfraz89.slipstream.scenarios.Device.connectedServer
import io.github.cfraz89.slipstream.scenarios.Device.freshInstall
import io.github.cfraz89.slipstream.scenarios.Device.logs
import io.github.cfraz89.slipstream.scenarios.Device.mark
import io.github.cfraz89.slipstream.scenarios.Device.openApp
import io.github.cfraz89.slipstream.scenarios.Device.sh
import io.github.cfraz89.slipstream.scenarios.Device.stopServers
import io.github.cfraz89.slipstream.scenarios.Device.ui
import io.github.cfraz89.slipstream.scenarios.Device.waitFor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Home keeps up with what changes while it's open, and is otherwise left alone. */
@RunWith(AndroidJUnit4::class)
class SetupWatchTest : Scenario() {
    @Before
    fun open() {
        sh("svc bluetooth enable")
        waitFor("Bluetooth") { sh("settings get global bluetooth_on").trim() == "1" }
        freshInstall()
        connectedServer()
        mark()
        openApp()
        awaitLog(NOTHING_LEFT)
    }

    @After
    fun bluetoothOn() {
        sh("svc bluetooth enable")
    }

    @Test
    fun noChecksWithoutAChange() {
        // What the launch itself changes.
        Thread.sleep(SETTLE_MS)
        mark()
        Thread.sleep(QUIET_MS)
        assertFalse("checked: ${logs()}", CHECK in logs())
    }

    @Test
    fun bluetoothTurnedOffAndOn() {
        sh("svc bluetooth disable")
        awaitText(BLUETOOTH_OFF)
        mark()
        sh("svc bluetooth enable")
        awaitGone(BLUETOOTH_OFF)
        awaitLog("Listening for Wireless iAP")
        awaitLog("Listening for CarPlay")
    }

    @Test
    fun turningOffLeavesTheAppRunning() {
        val pid = sh("pidof $PKG").trim()
        waitFor("the service") { SERVICE in sh("dumpsys activity services $PKG") }
        waitFor("the switch") { ui.findObject(By.desc("Enabled"))?.click() != null }
        waitFor("the service to stop") { SERVICE !in sh("dumpsys activity services $PKG") }
        Thread.sleep(SETTLE_MS)
        assertEquals(pid, sh("pidof $PKG").trim())
    }

    @Test
    fun theServerDies() {
        stopServers()
        awaitLog("Server gone")
        waitFor("a server issue") { SERVER_ISSUES.any { Device.shows(By.textContains(it)) } }
    }

    private companion object {
        const val SERVICE = ".SlipstreamService"
        const val CHECK = "Setup: "
        const val NOTHING_LEFT = "Setup: Loaded(value=[])"
        const val BLUETOOTH_OFF = "Bluetooth is off"
        const val SETTLE_MS = 5_000L
        const val QUIET_MS = 8_000L
    }
}
