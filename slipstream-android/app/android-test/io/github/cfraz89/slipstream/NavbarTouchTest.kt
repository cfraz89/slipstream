package io.github.cfraz89.slipstream

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.HEIGHT
import io.github.cfraz89.slipstream.HomeDisplay.Companion.WIDTH
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeDash
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The bars over an app that hides the system bars. */
@RunWith(AndroidJUnit4::class)
class NavbarTouchTest {
    @get:Rule val home = HomeDisplay()
    private val panel get() = HomeBars.current!!.panels.first()
    private val status get() = HomeBars.current!!.panels.last()

    @Before
    fun open() {
        home.waitFor("the status bar") { HomeBars.current != null && showsAt(status.rect) }
        start()
        awaitGrip()
    }

    /** NEW_TASK | MULTIPLE_TASK: the display refuses to relaunch the last test's. */
    private fun start(extras: String = "") {
        home.sh("logcat -c; am start --display ${Shell.displayId} -f 0x18000000 -n $IMMERSIVE $extras")
    }

    private fun awaitInsets(what: String, insets: String) = home.waitFor(what) {
        home.sh("logcat -d -s -v raw $INSETS_TAG").trim().lines().last() == insets
    }

    @Test
    fun onlyAppsShowingTheSystemBarsAreInset() {
        awaitInsets("no insets without the system bars", "0,0,0,0")
        assertEquals(Rect(0, 0, WIDTH, HEIGHT), home.bounds("$APP_ID.test"))
        start("--ez $KEEP_BARS true")
        awaitInsets("insets for the bars", "0,${status.flat!!.bottom},0,${HEIGHT - panel.flat!!.top}")
        home.waitFor("the bars") { showsAt(panel.flat!!) && showsAt(status.flat!!) }
        assertEquals(Rect(0, 0, WIDTH, HEIGHT), home.bounds("$APP_ID.test"))
    }

    @Test
    fun aTouchAtTheScreensEdgeReachesTheNavbarsButtons() {
        start("--ez $KEEP_BARS true")
        home.waitFor("the bar") { showsAt(panel.flat!!) }
        // Android can lose a touch while the app opens and the bar expands.
        Thread.sleep(SETTLE_MS)
        // The dash's, after Back.
        val x = panel.rect.left + panel.rect.height() * 1.8f
        val touch = DeviceDisplay.touch(0, 0, WIDTH, HEIGHT)
        touch.touch(Touch.DOWN, 0, x, HEIGHT - 1f)
        touch.touch(Touch.UP, 0, x, HEIGHT - 1f)
        home.waitFor("the dash", 5_000) { HomeDash.isOpen }
    }

    @After
    fun close() = DeviceDisplay.launchHome()

    @Test
    fun aFlickFromTheGripRevealsItWheneverItLifts() = LIFTS_MS.forEach { lift ->
        flickInFrom(panel.grip!!, lift)
        home.waitFor("the bars after a lift at $lift ms", 3_000) { showsAt(panel.flat!!) && showsAt(status.flat!!) }
        awaitGrip()
    }

    @Test
    fun aFlickDownFromTheTopRevealsThemToo() {
        flickInFrom(status.flat!!, LIFTS_MS.last(), inward = -1)
        home.waitFor("the bars", 3_000) { showsAt(panel.flat!!) && showsAt(status.flat!!) }
        awaitGrip()
    }

    private fun awaitGrip() = home.waitFor("the grip alone") {
        panel.collapsed.value && showsAt(panel.grip!!) && !showsAt(status.flat!!)
    }

    /** Rests, then crosses the reveal's threshold [lift] ms before leaving the screen; [inward] is 1 for up. */
    private fun flickInFrom(grip: Rect, lift: Long, inward: Int = 1) {
        val touch = DeviceDisplay.touch(0, 0, WIDTH, HEIGHT)
        val x = grip.exactCenterX()
        val y = grip.exactCenterY()
        fun move(by: Float) = touch.touch(Touch.MOVE, 0, x, y - inward * by)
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
        touch.touch(Touch.UP, 0, x, y - inward * 320f)
    }

    private fun showsAt(rect: Rect) = home.showsAt(rect)

    private companion object {
        const val IMMERSIVE = "$APP_ID.test/$APP_ID.ImmersiveActivity"
        const val STEP_MS = 30L
        const val SETTLE_MS = 1_500L
        val LIFTS_MS = listOf(0L, 30L, 60L, 80L, 100L, 200L)
    }
}
