package io.github.cfraz89.slipstream

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SetupActionsTest {
    /** As when it's disabled: installed, with no activity to open. */
    @Test
    fun anAndroidAutoWithoutSettingsOpensThePhones() {
        val context = RuntimeEnvironment.getApplication()
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val settings = ComponentName("com.android.settings", "Settings")
        shadowOf(context).checkActivities(true)
        shadowOf(context.packageManager).addActivityIfNotPresent(settings)
        shadowOf(context.packageManager).addIntentFilterForActivity(
            settings, IntentFilter(Settings.ACTION_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) },
        )
        SetupActions.step(activity, SetupIssue.ANDROID_AUTO_SERVER).onClick()
        assertEquals(Settings.ACTION_SETTINGS, shadowOf(activity).nextStartedActivity?.action)
    }
}
