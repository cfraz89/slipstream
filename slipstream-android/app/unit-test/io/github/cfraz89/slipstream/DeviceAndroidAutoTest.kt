package io.github.cfraz89.slipstream

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Whether a device supports Android Auto: detected, unless the user sets it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DeviceAndroidAutoTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val dash = "00:11:22:33:44:55"

    private fun supported() = Devices.androidAuto(context, dash)

    private fun see() = Devices.sawAndroidAuto(context, dash, "test")

    @Test
    fun unknownUntilSeen() {
        Devices.setEnabled(context, dash, "Dash", true)
        assertNull(supported())
        see()
        assertEquals(true, supported())
    }

    @Test
    fun theUsersAnswerReplacesWhatWasSeen() {
        Devices.setEnabled(context, dash, "Dash", true)
        see()
        Devices.setAndroidAuto(context, dash, "Dash", false)
        see()
        assertEquals(false, supported())
        Devices.setAndroidAuto(context, dash, "Dash", true)
        assertEquals(true, supported())
    }

    @Test
    fun settingItOnAnUnlistedDeviceLeavesItUnset() {
        Devices.setAndroidAuto(context, dash, "Dash", true)
        assertEquals(true, supported())
        assertEquals(DeviceUse.UNSET, Devices.use(context, dash))
    }

    @Test
    fun aSeenDeviceIsUnsetUntilTheUserChooses() {
        assertNull(Devices.use(context, dash))
        Devices.seen(context, dash, "Dash")
        assertEquals(DeviceUse.UNSET, Devices.use(context, dash))
        assertEquals(true, Devices.disabled(context, dash))
        Devices.setEnabled(context, dash, "Dash", false)
        Devices.seen(context, dash, "Dash 2")
        assertEquals(DeviceUse.DISABLED, Devices.use(context, dash))
        Devices.setEnabled(context, dash, "Dash", true)
        assertEquals(DeviceUse.ENABLED, Devices.use(context, dash))
    }
}
