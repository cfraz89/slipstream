package io.github.cfraz89.slipstream

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Profiles that each held a device's address or name, or "any". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ProfilesMigrateTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val dash = "00:11:22:33:44:55"

    private fun profile(name: String, target: String) = Profiles.add(context, name).also {
        Profiles.prefsOf(context, it.id).edit().putString("target", target).commit()
    }

    private fun bluetooth(on: Boolean) {
        shadowOf(context).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT)
        shadowOf(context.getSystemService(BluetoothManager::class.java).adapter).setEnabled(on)
    }

    private fun assigned() = Profiles.devices(context).associate { it.address to it.profile }

    @Test
    fun anyBecomesTheDefaultWithoutBluetooth() {
        val any = profile("Any", "any")
        Profiles.migrate(context)
        assertEquals(any.id, Profiles.default(context).id)
    }

    @Test
    fun aDeviceWaitsForBluetooth() {
        val bike = profile("Bike", dash)
        bluetooth(on = false)
        Profiles.migrate(context)
        assertEquals(emptyMap<String, String>(), assigned())
        bluetooth(on = true)
        Profiles.migrate(context)
        assertEquals(mapOf(dash to bike.id), assigned())
    }
}
