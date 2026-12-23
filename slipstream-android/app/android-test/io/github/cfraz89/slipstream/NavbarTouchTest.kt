package io.github.cfraz89.slipstream

import android.graphics.Rect
import android.os.Build
import android.view.inspector.WindowInspector
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.HEIGHT
import io.github.cfraz89.slipstream.HomeDisplay.Companion.WIDTH
import io.github.cfraz89.slipstream.launcher.HomeBars
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The navbar over an app that hides the system bars. */
@RunWith(AndroidJUnit4::class)
class NavbarTouchTest {
    @get:Rule val home = HomeDisplay()
    private val panel get() = HomeBars.current!!.panels.single()

    @Before
    fun open() {
        assumeTrue("Android 13 reports hidden bars differently", Build.VERSION.SDK_INT >= 34)
        home.waitFor("the navbar") { HomeBars.current != null && showsAt(panel.rect) }
        home.sh("am start --display ${Shell.displayId} -n $IMMERSIVE")
        awaitGrip()
    }

    @After
    fun close() = DeviceDisplay.goHome(home.context)

    @Test
    fun aFlickFromTheGripRevealsItWheneverItLifts() = LIFTS_MS.forEach { lift ->
        flickInFrom(panel.grip!!, lift)
        home.waitFor("the navbar after a lift at $lift ms", 3_000) { showsAt(panel.flat!!) }
        awaitGrip()
    }

    private fun awaitGrip() = home.waitFor("the grip") { panel.collapsed.value && showsAt(panel.grip!!) }

    /** Rests, then crosses the reveal's threshold [lift] ms before leaving the screen. */
    private fun flickInFrom(grip: Rect, lift: Long) {
        val touch = DeviceDisplay.touch(0, 0, WIDTH, HEIGHT)
        val x = grip.exactCenterX()
        val y = grip.exactCenterY()
        fun move(up: Float) = touch.touch(Touch.MOVE, 0, x, y - up)
        touch.touch(Touch.DOWN, 0, x, y)
        repeat(4) {
            Thread.sleep(STEP_MS)
            move(0f)
        }
        move(90f)
        Thread.sleep(lift / 2)
        move(230f)
        Thread.sleep(lift - lift / 2)
        move(320f)
        touch.touch(Touch.UP, 0, x, y - 320f)
    }

    private fun showsAt(rect: Rect) = WindowInspector.getGlobalWindowViews().any {
        val at = IntArray(2).also(it::getLocationOnScreen)
        it.display?.displayId == HomeBars.current?.displayId && it.isShown &&
            Rect(at[0], at[1], at[0] + it.width, at[1] + it.height) == rect
    }

    private companion object {
        const val IMMERSIVE = "$APP_ID.test/$APP_ID.ImmersiveActivity"
        const val STEP_MS = 30L
        val LIFTS_MS = listOf(0L, 30L, 60L, 80L, 100L, 200L)
    }
}
