package io.github.cfraz89.slipstream.scenarios

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.scenarios.Device.PKG
import io.github.cfraz89.slipstream.scenarios.Device.freshInstall
import io.github.cfraz89.slipstream.scenarios.Device.sh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** An older build, by its CI build number, in place of a newer one. */
@RunWith(AndroidJUnit4::class)
class OlderBuildTest : Scenario() {
    private fun version() = sh("dumpsys package $PKG").lineSequence().first { "versionName=" in it }.substringAfter("=").trim()

    private fun paired() = "paired" in sh("run-as $PKG cat shared_prefs/adb.xml")

    @Test
    fun anOlderBuildInstallsKeepingSettings() {
        freshInstall()
        val newer = version()
        Device.setPaired()
        Device.installOlder()
        assertNotEquals(newer, version())
        assertTrue("settings kept", paired())
        Device.install()
        assertEquals(newer, version())
        assertTrue("settings kept", paired())
    }
}
