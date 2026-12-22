package io.github.cfraz89.slipstream.scenarios

import android.Manifest
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until
import io.github.cfraz89.slipstream.scenarios.Device.DEVELOPER_OPTIONS
import io.github.cfraz89.slipstream.scenarios.Device.NOT_PAIRED
import io.github.cfraz89.slipstream.scenarios.Device.PERMISSIONS
import io.github.cfraz89.slipstream.scenarios.Device.SERVER_ISSUES
import io.github.cfraz89.slipstream.scenarios.Device.WIRELESS_DEBUGGING
import io.github.cfraz89.slipstream.scenarios.Device.assertServerIssue
import io.github.cfraz89.slipstream.scenarios.Device.awaitGone
import io.github.cfraz89.slipstream.scenarios.Device.awaitLog
import io.github.cfraz89.slipstream.scenarios.Device.awaitText
import io.github.cfraz89.slipstream.scenarios.Device.freshInstall
import io.github.cfraz89.slipstream.scenarios.Device.granted
import io.github.cfraz89.slipstream.scenarios.Device.mark
import io.github.cfraz89.slipstream.scenarios.Device.openApp
import io.github.cfraz89.slipstream.scenarios.Device.setPaired
import io.github.cfraz89.slipstream.scenarios.Device.settings
import io.github.cfraz89.slipstream.scenarios.Device.sh
import io.github.cfraz89.slipstream.scenarios.Device.ui
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/** What a fresh install, with no server, asks for. */
@RunWith(AndroidJUnit4::class)
class SetupTest : Scenario() {
    @Before
    fun install() {
        freshInstall()
        REQUIRED.forEach { sh("pm revoke ${Device.PKG} $it") }
    }

    @Test
    fun developerOptionsOff() {
        settings(developerOptions = false, wirelessDebugging = false)
        openApp()
        // Android 17 hides the setting from apps.
        assertServerIssue(if (Build.VERSION.SDK_INT >= 37) WIRELESS_DEBUGGING else DEVELOPER_OPTIONS)
        awaitText(PERMISSIONS)
    }

    @Test
    fun wirelessDebuggingOff() {
        openApp()
        assertServerIssue(WIRELESS_DEBUGGING)
    }

    @Test
    fun notPaired() {
        settings(developerOptions = true, wirelessDebugging = true)
        openApp()
        assertServerIssue(NOT_PAIRED)
    }

    /** Over adb's classic port, open as run.sh leaves it; the emulator's adbd takes any key. */
    @Test
    fun pairedAppStartsServer() {
        setPaired()
        mark()
        openApp()
        awaitLog("Server connected")
        (SERVER_ISSUES + PERMISSIONS).forEach { awaitGone(it) }
    }

    @Test
    fun allowPromptsForPermissions() {
        openApp()
        awaitText(PERMISSIONS)
        val setupAllow = By.text(Pattern.compile("(?i)allow"))
        (ui.wait(Until.findObject(setupAllow), 5_000) ?: error("Missing permissions action")).click()
        // A dialog per permission group.
        val allow = By.res(Pattern.compile("$CONTROLLER:id/permission_allow.*_button"))
        var answered = 0
        while (answered < 10) {
            val button = ui.wait(Until.findObject(allow), 5_000) ?: break
            try {
                button.click()
                answered++
            } catch (_: StaleObjectException) {
            }
            ui.waitForIdle()
        }
        assertTrue(
            "no permission dialog: ${ui.findObjects(By.pkg(CONTROLLER)).map { "${it.text} (${it.resourceName})" }}",
            answered > 0,
        )
        REQUIRED.forEach { assertTrue("$it granted", granted(it)) }
        awaitGone(PERMISSIONS)
    }

    companion object {
        const val CONTROLLER = "com.android.permissioncontroller"

        /** SettingsActivity.PERMISSIONS. */
        val REQUIRED = listOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.NEARBY_WIFI_DEVICES,
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.READ_MEDIA_IMAGES,
        )
    }
}
