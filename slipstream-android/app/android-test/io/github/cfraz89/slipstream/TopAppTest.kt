package io.github.cfraz89.slipstream

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.DOCKED
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** [Shell.topApp], as the shell server tells it. */
@RunWith(AndroidJUnit4::class)
class TopAppTest {
    @get:Rule val home = HomeDisplay()

    @Test
    fun followsTheDisplay() {
        awaitTop(DOCKED)
        home.sh("am start --display ${Shell.displayId} -f 0x18000000 -n $APP")
        awaitTop(APP.substringBefore('/'))
        DeviceDisplay.goHome(home.context)
        awaitTop(DOCKED)
    }

    /** A preview docks nothing. */
    @Test
    fun followsAPreviewAndBack() {
        home.preview { awaitTop(APP_ID) }
        awaitTop(DOCKED)
    }

    private fun awaitTop(app: String) = home.waitFor("$app on top") { Shell.topApp == app }

    private companion object {
        const val APP = "$APP_ID.test/$APP_ID.ImmersiveActivity"
    }
}
