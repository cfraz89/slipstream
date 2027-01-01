package io.github.cfraz89.slipstream.scenarios

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until
import io.github.cfraz89.slipstream.scenarios.Device.awaitGone
import io.github.cfraz89.slipstream.scenarios.Device.awaitText
import io.github.cfraz89.slipstream.scenarios.Device.connectedServer
import io.github.cfraz89.slipstream.scenarios.Device.freshInstall
import io.github.cfraz89.slipstream.scenarios.Device.openApp
import io.github.cfraz89.slipstream.scenarios.Device.setDevice
import io.github.cfraz89.slipstream.scenarios.Device.sh
import io.github.cfraz89.slipstream.scenarios.Device.ui
import io.github.cfraz89.slipstream.scenarios.Device.waitFor
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A device tapped on home that isn't there. */
@RunWith(AndroidJUnit4::class)
class ConnectionFailureTest : Scenario() {
    @Before
    fun openHome() {
        sh("svc bluetooth enable")
        waitFor("Bluetooth") { sh("settings get global bluetooth_on").trim() == "1" }
        freshInstall()
        setDevice(enabled = false)
        connectedServer()
        openApp()
        awaitText("Ready to connect")
    }

    @Test
    fun theErrorCardSaysWhyUntilRetriedOrDismissed() {
        tap("Dash")
        awaitText(TITLE, ANSWER_MS)
        awaitText("No answer")
        awaitText("Report issue")
        awaitText("Dash")
        tap("Retry")
        awaitGone(TITLE)
        awaitText("Connecting to")
        awaitText(TITLE, ANSWER_MS)
        waitFor("Dismiss") { ui.findObject(By.desc("Dismiss"))?.click() != null }
        awaitGone(TITLE)
        awaitText("Ready to connect")
        awaitText("Dash")
    }

    @Test
    fun cancelGoesBackToTheDevices() {
        tap("Dash")
        awaitText("Connecting to")
        waitFor("the devices to go") { !ui.hasObject(By.text("Dash")) }
        tap("CANCEL")
        awaitText("Ready to connect")
        waitFor("the devices") { ui.hasObject(By.text("Dash")) }
        assertFalse("The cancelled attempt failed", ui.wait(Until.hasObject(By.text(TITLE)), ANSWER_MS) == true)
    }

    private fun tap(text: String) = waitFor("\"$text\" to tap") {
        try {
            ui.findObject(By.text(text))?.click() != null
        } catch (_: StaleObjectException) {
            false
        }
    }

    private companion object {
        const val TITLE = "Couldn't connect to Dash"
        const val ANSWER_MS = 30_000L
    }
}
