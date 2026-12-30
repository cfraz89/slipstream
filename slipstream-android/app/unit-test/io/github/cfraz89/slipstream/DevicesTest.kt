package io.github.cfraz89.slipstream

import android.app.Application
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Which devices may connect, and removing them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DevicesTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val dash = "00:11:22:33:44:55"
    private val car = "00:11:22:33:44:66"

    @After
    fun clear() {
        Devices.once = null
    }

    @Test
    fun oneWithoutAutoconnectIsAllowedOnlyWhileConnectedByHand() {
        Devices.setEnabled(context, dash, "Dash", false)
        Devices.setEnabled(context, car, "Car", false)
        assertFalse(Profiles.accepts(context, dash))
        Devices.once = UntilGone(dash)
        assertTrue(Profiles.accepts(context, dash))
        assertFalse(Profiles.accepts(context, car))
        assertEquals(DeviceUse.DISABLED, Devices.use(context, dash))
        Devices.once = null
        assertFalse(Profiles.accepts(context, dash))
    }

    @Test
    fun aRemovedDevicesSettingsGoAndOthersStay() {
        val profile = Profiles.add(context, "Ride").id
        for (address in listOf(dash, car)) {
            Devices.setEnabled(context, address, "Dash", true)
            Devices.edit(context, address, "Dash") { it.copy(label = "Named", sound = SoundOutput.PHONE) }
            DevicePrefs.put(context, address, "scale", "150")
            Mappings.setOrder(context, address, listOf(Mapping.DPAD))
            Profiles.assign(context, address, "Dash", profile)
        }
        val order = Mappings.controls(context, car)

        Devices.forget(context, dash.lowercase())

        assertEquals(listOf(car), Devices.all(context).map { it.address })
        assertNull(Devices.use(context, dash))
        assertNull(Profiles.profileOf(context, dash))
        assertEquals("100", DevicePrefs.get(context, dash, "scale", "100"))
        assertEquals("150", DevicePrefs.get(context, car, "scale", "100"))
        assertEquals(profile, Profiles.profileOf(context, car)?.id)
        assertEquals(order, Mappings.controls(context, car))
    }

    @Test
    fun namingItInAndroidDoesntListARemovedDevice() {
        Devices.named(context, dash, "Barbie")
        assertFalse(Devices.known(context, dash))
    }
}
