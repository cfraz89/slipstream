package io.github.cfraz89.slipstream.scenarios

import android.Manifest
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.scenarios.Device.PKG
import io.github.cfraz89.slipstream.scenarios.Device.awaitLog
import io.github.cfraz89.slipstream.scenarios.Device.freshInstall
import io.github.cfraz89.slipstream.scenarios.Device.granted
import io.github.cfraz89.slipstream.scenarios.Device.logs
import io.github.cfraz89.slipstream.scenarios.Device.logsDropped
import io.github.cfraz89.slipstream.scenarios.Device.mark
import io.github.cfraz89.slipstream.scenarios.Device.openApp
import io.github.cfraz89.slipstream.scenarios.Device.sh
import io.github.cfraz89.slipstream.scenarios.Device.waitFor
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The app listens for devices over Bluetooth once it has its permissions. */
@RunWith(AndroidJUnit4::class)
class ListeningServiceTest : Scenario() {
    @Before
    fun install() {
        sh("svc bluetooth enable")
        waitFor("Bluetooth") { sh("settings get global bluetooth_on").trim() == "1" }
        freshInstall()
    }

    /** Full access granted before the app asked for partial access leaves the partial one denied. */
    @Test
    fun fullPhotoAccess() {
        grant(Manifest.permission.READ_MEDIA_IMAGES)
        if (Build.VERSION.SDK_INT >= 34) assertFalse(granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
        assertListens()
    }

    @Test
    fun selectedPhotosOnly() {
        assumeTrue(Build.VERSION.SDK_INT >= 34)
        grant(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        assertFalse(granted(Manifest.permission.READ_MEDIA_IMAGES))
        assertListens()
    }

    @Test
    fun afterAnUpdateWithoutOpeningIt() {
        grant(Manifest.permission.READ_MEDIA_IMAGES)
        assertListens()
        mark()
        Device.install()
        // The update's broadcast queues behind other apps' receivers.
        awaitListening(BROADCAST_MS)
    }

    @Test
    fun scansOnlyWhileOpen() {
        grant(Manifest.permission.READ_MEDIA_IMAGES)
        assertListens()
        awaitLog(SCANNING)
        sh("input keyevent KEYCODE_HOME")
        Thread.sleep(SETTLE_MS)
        mark()
        Thread.sleep(SCAN_INTERVAL_MS)
        assertFalse("scanned", SCANNING in logs())
        openApp()
        awaitLog(SCANNING)
    }

    private fun grant(photos: String) = (BASE + photos).forEach {
        val result = sh("pm grant $PKG $it 2>&1")
        check(granted(it)) { "$it not granted: $result" }
    }

    private fun assertListens() {
        mark()
        openApp()
        try {
            awaitListening()
        } catch (failure: AssertionError) {
            if (!logsDropped()) throw failure
            sh("am force-stop $PKG")
            mark()
            openApp()
            awaitListening()
        }
    }

    private fun awaitListening(timeoutMs: Long = 20_000) {
        awaitLog("Listening for Wireless iAP", timeoutMs)
        awaitLog("Listening for CarPlay")
        waitFor("the service in the foreground") { "isForeground=true" in sh("dumpsys activity services $PKG/.SlipstreamService") }
    }

    private companion object {
        const val BROADCAST_MS = 60_000L
        const val SCANNING = "Scanning for devices"
        const val SCAN_INTERVAL_MS = 16_000L
        const val SETTLE_MS = 2_000L
        val BASE = listOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.NEARBY_WIFI_DEVICES,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    }
}
