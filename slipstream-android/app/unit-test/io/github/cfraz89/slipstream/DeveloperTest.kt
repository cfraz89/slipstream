package io.github.cfraz89.slipstream

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DeveloperTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun installed(version: String) {
        shadowOf(context.packageManager).getInternalMutablePackageInfo(context.packageName).versionName = version
    }

    /** One that declares a dial, as Benchy does. */
    private fun dial(address: String) = address.also {
        Schemes.identified(context, DeviceIdentity(null, null, "Linux", null, address = it))
        Schemes.declared(context, it, intArrayOf(23, 4, 19, 20))
    }

    @Test
    fun onlyLocalBuildsHaveIt() {
        val versions = listOf("0.10.0-local", "0.10.0-local-overlay", "0.10.0", "0.10.0-dev", "0.10.0-beta.2", "0.10.0-local.1")
        assertEquals(listOf(true, true, false, false, false, false), versions.map(Developer::isLocal))
    }

    @Test
    fun anOverrideStandsInForTheDevicesSwitchgearUntilItsOff() {
        installed("0.10.0-local")
        val address = dial("00:00:00:00:02:01")
        val before = Schemes.switchgear(context, address)
        assertEquals("knob", Schemes.active(context).type.id)
        for (override in SwitchgearOverride.entries) {
            Schemes.setOverride(context, address, override)
            assertEquals(override, Schemes.override(context, address))
            assertEquals(override.switchgear, Schemes.switchgear(context, address))
        }
        Schemes.setOverride(context, address, SwitchgearOverride.CFMOTO)
        assertEquals(SwitchgearType.CfmotoPad, Schemes.active(context).type)
        assertEquals(emptyList<SwitchgearType>(), Schemes.types(context, address))
        Schemes.setOverride(context, address, null)
        assertNull(Schemes.override(context, address))
        assertEquals(before, Schemes.switchgear(context, address))
    }

    @Test
    fun otherBuildsIgnoreAnOverride() {
        installed("0.10.0-local")
        val address = dial("00:00:00:00:02:02")
        val before = Schemes.switchgear(context, address)
        Schemes.setOverride(context, address, SwitchgearOverride.CFMOTO)
        installed("0.10.0-dev")
        assertEquals(before, Schemes.switchgear(context, address))
    }
}
