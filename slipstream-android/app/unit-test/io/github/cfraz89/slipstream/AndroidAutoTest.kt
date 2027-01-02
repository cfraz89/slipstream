package io.github.cfraz89.slipstream

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import io.github.cfraz89.slipstream.aa.AndroidAuto
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AndroidAutoTest {
    private val context = RuntimeEnvironment.getApplication()
    private val packages = context.packageManager

    @Test
    fun missing() {
        assertFalse(AndroidAuto.installed(context))
        assertFalse(AndroidAuto.usable(context))
    }

    @Test
    fun theFactoryStubIsNotUsable() {
        shadowOf(packages).installPackage(PackageInfo().apply { packageName = AndroidAuto.PACKAGE })
        assertTrue(AndroidAuto.installed(context))
        assertFalse(AndroidAuto.usable(context))
    }

    @Test
    fun usableEvenWhileDisabled() {
        val settings = ComponentName(AndroidAuto.PACKAGE, "Settings")
        shadowOf(packages).addActivityIfNotPresent(settings)
        shadowOf(packages).addIntentFilterForActivity(
            settings, IntentFilter(AndroidAuto.settings().action).apply { addCategory(Intent.CATEGORY_DEFAULT) },
        )
        assertTrue(AndroidAuto.usable(context))
        packages.setApplicationEnabledSetting(AndroidAuto.PACKAGE, PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, 0)
        assertFalse(AndroidAuto.enabled(context))
        assertTrue(AndroidAuto.usable(context))
    }
}
