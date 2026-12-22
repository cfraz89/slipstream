package io.github.cfraz89.slipstream.scenarios

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import io.github.cfraz89.slipstream.scenarios.Device.NOT_PAIRED
import io.github.cfraz89.slipstream.scenarios.Device.PKG
import io.github.cfraz89.slipstream.scenarios.Device.assertServerIssue
import io.github.cfraz89.slipstream.scenarios.Device.awaitLog
import io.github.cfraz89.slipstream.scenarios.Device.freshInstall
import io.github.cfraz89.slipstream.scenarios.Device.mark
import io.github.cfraz89.slipstream.scenarios.Device.openApp
import io.github.cfraz89.slipstream.scenarios.Device.settings
import io.github.cfraz89.slipstream.scenarios.Device.sh
import io.github.cfraz89.slipstream.scenarios.Device.stopServers
import io.github.cfraz89.slipstream.scenarios.Device.ui
import io.github.cfraz89.slipstream.scenarios.Device.waitFor
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WirelessPairingTest : Scenario() {
    @After
    fun disableDebugging() {
        sh("am force-stop $PKG")
        settings(developerOptions = true, wirelessDebugging = false)
    }

    @Test
    fun pairAndRestart() {
        freshInstall()
        enableDeveloperOptions()
        settings(developerOptions = true, wirelessDebugging = true)
        // Automatic pairing uses the reader when Slipstream can enable it.
        sh("pm grant $PKG android.permission.WRITE_SECURE_SETTINGS")
        check(Device.granted("android.permission.WRITE_SECURE_SETTINGS"))
        sh("pm grant $PKG android.permission.POST_NOTIFICATIONS")
        openApp()
        assertServerIssue(NOT_PAIRED)
        mark()
        val pair = ui.wait(Until.findObject(By.text("PAIR")), 10_000) ?: error("Missing Pair action")
        pair.click()
        waitFor("PairingReader enabled") {
            "io.github.cfraz89.slipstream/io.github.cfraz89.slipstream.PairingReader" in
                sh("settings get secure enabled_accessibility_services")
        }
        waitFor("the pairing reader to open Settings") {
            "Opened the pairing dialog" in Device.logs() || "Opened wireless debugging" in Device.logs()
        }
        try {
            awaitLog("Opened the pairing dialog")
        } catch (failure: AssertionError) {
            throw AssertionError("Pairing reader log: ${Device.logs()}", failure)
        }
        awaitLog("Server connected")

        sh("am force-stop $PKG")
        stopServers()
        mark()
        openApp()
        awaitLog("Server connected")
    }

    // Writing the global setting alone can leave the Settings activity disabled.
    private fun enableDeveloperOptions() {
        fun disabled() = "DevelopmentSettingsDisabledActivity" in
            sh("cmd package resolve-activity --brief -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS")
        if (!disabled()) return
        settings(developerOptions = false, wirelessDebugging = false)
        sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; am start -W -a android.settings.DEVICE_INFO_SETTINGS")
        val build = By.text("Build number")
        waitFor("Build number") {
            if (!ui.hasObject(build)) ui.swipe(ui.displayWidth / 2, ui.displayHeight * 3 / 4, ui.displayWidth / 2, ui.displayHeight / 4, 20)
            ui.hasObject(build)
        }
        val point = ui.findObject(build).visibleCenter
        repeat(7) { ui.click(point.x, point.y) }
        waitFor("Developer options activity") { !disabled() }
        ui.pressHome()
    }
}
