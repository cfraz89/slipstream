package io.github.cfraz89.slipstream

import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An app that redraws without pause. */
@RunWith(AndroidJUnit4::class)
class FrameRateTest {
    @get:Rule val home = HomeDisplay()

    @After
    fun close() = DeviceDisplay.goHome(home.context)

    @Test
    fun theDisplayDrawsNoFasterThanTheDevice() {
        assumeTrue("Android 13 can't hold a display to a rate", Build.VERSION.SDK_INT >= 34)
        home.sh("am start --display ${Shell.displayId} -n $ANIMATED")
        home.waitFor(ANIMATED) { home.taskVisible(ANIMATED) }
        Thread.sleep(SETTLE_MS)
        val before = HomeDisplay.frames.get()
        Thread.sleep(MEASURE_S * 1000L)
        val fps = (HomeDisplay.frames.get() - before) / MEASURE_S.toFloat()
        Log.i("FrameRateTest", "$fps fps; ${Shell.workload()}")
        assertTrue("${home.bounds("$APP_ID.test")} at $fps fps", home.taskVisible(ANIMATED) && fps <= HomeDisplay.FPS * 1.2f)
    }

    private companion object {
        const val ANIMATED = "$APP_ID.test/$APP_ID.AnimatedActivity"
        const val SETTLE_MS = 2_000L
        const val MEASURE_S = 4
    }
}
