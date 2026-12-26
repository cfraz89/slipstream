package io.github.cfraz89.slipstream

import android.graphics.Rect
import android.view.WindowInsets.Type.navigationBars
import android.view.WindowInsets.Type.statusBars
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppInsetsTest {
    private val display = Rect(0, 0, 1280, 720)

    private fun frames(left: Int, top: Int, right: Int, bottom: Int) = AppInsets.frames(display, Rect(left, top, right, bottom))

    @Test
    fun eachBarIsAnInsetFromItsEdge() {
        val status = Rect(0, 0, 1280, 30)
        assertEquals(mapOf(statusBars() to status, navigationBars() to Rect(0, 630, 1280, 720)), frames(0, 30, 1280, 630))
        assertEquals(mapOf(statusBars() to status, navigationBars() to Rect(0, 0, 90, 720)), frames(90, 30, 1280, 720))
        assertEquals(mapOf(statusBars() to status, navigationBars() to Rect(1190, 0, 1280, 720)), frames(0, 30, 1190, 720))
    }

    @Test
    fun barsStackedAtTheTopAreOne() = assertEquals(mapOf(statusBars() to Rect(0, 0, 1280, 120)), frames(0, 120, 1280, 720))

    @Test
    fun withoutBarsThereAreNone() = assertEquals(emptyMap<Int, Rect>(), frames(0, 0, 1280, 720))
}
