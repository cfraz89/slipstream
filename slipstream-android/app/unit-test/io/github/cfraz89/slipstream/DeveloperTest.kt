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
        Mappings.identified(context, DeviceIdentity(null, null, "Linux", null, address = it))
        Mappings.declared(context, it, intArrayOf(23, 4, 19, 20))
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
        val before = Mappings.switchgear(context, address)
        assertEquals("knob", Mappings.active(context).type.id)
        for (override in SwitchgearOverride.entries) {
            Mappings.setOverride(context, address, override)
            assertEquals(override, Mappings.override(context, address))
            assertEquals(override.switchgear, Mappings.switchgear(context, address))
        }
        Mappings.setOverride(context, address, SwitchgearOverride.CFMOTO)
        assertEquals(SwitchgearType.CfmotoPad, Mappings.active(context).type)
        assertEquals(emptyList<SwitchgearType>(), Mappings.types(context, address))
        Mappings.setOverride(context, address, null)
        assertNull(Mappings.override(context, address))
        assertEquals(before, Mappings.switchgear(context, address))
    }

    @Test
    fun otherBuildsIgnoreAnOverride() {
        installed("0.10.0-local")
        val address = dial("00:00:00:00:02:02")
        val before = Mappings.switchgear(context, address)
        Mappings.setOverride(context, address, SwitchgearOverride.CFMOTO)
        installed("0.10.0-dev")
        assertEquals(before, Mappings.switchgear(context, address))
    }
}
