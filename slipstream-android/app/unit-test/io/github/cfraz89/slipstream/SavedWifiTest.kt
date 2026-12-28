package io.github.cfraz89.slipstream

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SavedWifiTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun eachDeviceKeepsItsLatest() {
        SavedWifi(context).run {
            save(BIKE, WifiDetails("bike", "first"))
            save(BIKE, WifiDetails("bike", "second"))
            save(CAR, WifiDetails("car", null))
        }
        assertEquals(WifiDetails("bike", "second"), SavedWifi(context).of(BIKE.lowercase()))
        assertEquals(WifiDetails("car", null), SavedWifi(context).of(CAR))
    }

    @Test
    fun forgetsOnlyTheOneAsked() {
        val saved = SavedWifi(context)
        saved.save(BIKE, WifiDetails("bike", "secret"))
        saved.save(CAR, WifiDetails("car", "secret"))
        saved.forget(BIKE)
        assertNull(saved.of(BIKE))
        assertEquals(WifiDetails("car", "secret"), saved.of(CAR))
    }

    @Test
    fun aMalformedFileHoldsNothing() {
        File(context.noBackupFilesDir, "wifi.json").writeText("{")
        assertNull(SavedWifi(context).of(BIKE))
    }

    @Test
    fun anEmptyPassphraseIsAnOpenNetwork() {
        assertEquals(WifiDetails("bike", null), WifiDetails("bike", ""))
    }

    @Test
    fun thePassphraseStaysOutOfLogs() {
        assertFalse("secret" in WifiDetails("bike", "secret").toString())
    }

    private companion object {
        const val BIKE = "AA:BB:CC:DD:EE:FF"
        const val CAR = "00:11:22:33:44:55"
    }
}
