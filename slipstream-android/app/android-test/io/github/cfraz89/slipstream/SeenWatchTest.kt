package io.github.cfraz89.slipstream

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.launcher.HomeOverlay
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** [Shell.seen], as the shell server tells it. */
@RunWith(AndroidJUnit4::class)
class SeenWatchTest {
    @get:Rule val home = HomeDisplay()

    @Test
    fun followsTheDisplay() {
        home.waitFor("home alone") { Shell.seen?.covered == false }
        home.sh("am start --display ${Shell.displayId} -f 0x18000000 -n $IMMERSIVE")
        home.waitFor("the app, hiding the bars") {
            Shell.seen?.run { top == APP && covered && immersive && recent.firstOrNull() == APP } == true
        }
        DeviceDisplay.launchHome()
        home.waitFor("home over the app") { Shell.seen?.run { !covered && !immersive } == true }
    }

    @Test
    fun closedOverNothingTheOverlayReturns() {
        HomeOverlay.close()
        home.waitFor("the overlay", 8_000) { HomeOverlay.isOpen }
    }

    private companion object {
        const val APP = "$APP_ID.test"
        const val IMMERSIVE = "$APP/$APP_ID.ImmersiveActivity"
    }
}
