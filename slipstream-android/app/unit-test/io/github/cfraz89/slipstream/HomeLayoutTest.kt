package io.github.cfraz89.slipstream

import android.app.Application
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.graphics.Rect
import android.os.Looper
import io.github.cfraz89.slipstream.Navbar.Edge
import io.github.cfraz89.slipstream.launcher.Side
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class HomeLayoutTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val wide = Rect(10, 20, 1210, 620)

    @Test
    fun autoFollowsOrientationAndExplicitEdgesStayPut() {
        assertEquals(Edge.LEFT, Navbar.placed(Edge.AUTO, 1200, 600))
        assertEquals(Edge.BOTTOM, Navbar.placed(Edge.AUTO, 600, 1200))
        for (edge in Edge.entries - Edge.AUTO) {
            assertEquals(edge, Navbar.placed(edge, 1200, 600))
            assertEquals(edge, Navbar.placed(edge, 600, 1200))
        }
    }

    @Test
    fun theOverlaysMenusTakeTheNavbarsEdgeOrAutos() {
        fun side(view: Rect) = Navbar.side(context, Navbar.layout(context, view))
        for (edge in Edge.entries - Edge.AUTO) {
            Navbar.setEdge(context, edge)
            assertEquals(edge.name, side(wide).name)
        }
        Navbar.setModules(context, Navbar.modules(context).copy(on = emptySet()))
        assertEquals(Side.LEFT, side(wide))
        assertEquals(Side.BOTTOM, side(Rect(0, 0, 600, 1200)))
    }

    @Test
    fun disablingTheBarsLeavesAllSpaceToApps() {
        Navbar.setModules(context, Navbar.modules(context).copy(on = emptySet()))
        val layout = Navbar.layout(context, wide)
        assertEquals(emptyList<Navbar.Bar>(), layout.bars)
        assertEquals(wide, layout.apps)
    }

    @Test
    fun theStatusBarSpansTheTopWithTheNavbarBelowIt() {
        for (edge in Edge.entries - Edge.AUTO) {
            Navbar.setEdge(context, edge)
            val layout = Navbar.layout(context, wide)
            val status = layout.status!!.rect
            assertEquals(Rect(wide.left, wide.top, wide.right, status.bottom), status)
            assertEquals(Navbar.thicknessAt(context, Navbar.Kind.STATUS, 100), status.height())
            assertTrue(layout.bar!!.thickness > 2 * status.height() - 1)
            for (rect in listOf(layout.bar.rect, layout.apps)) assertTrue("$edge", rect.top >= status.bottom && wide.contains(rect))
            assertFalse("$edge", Rect.intersects(layout.bar.rect, layout.apps))
        }
    }

    @Test
    fun eachBarHasItsSize() {
        val before = Navbar.layout(context, wide)
        Navbar.setSize(context, Navbar.Kind.STATUS, 200)
        val after = Navbar.layout(context, wide)
        assertTrue(after.status!!.thickness > before.status!!.thickness)
        assertEquals(before.bar!!.thickness, after.bar!!.thickness)
    }

    @Test
    fun gripSwipesMustStartNearTheEdgeAndTravelInward() {
        val view = Rect(0, 0, 800, 480)
        for (edge in Edge.entries - Edge.AUTO) {
            val grip = when (edge) {
                Edge.LEFT -> Rect(0, 0, 40, 480)
                Edge.RIGHT -> Rect(760, 0, 800, 480)
                Edge.TOP -> Rect(0, 0, 800, 40)
                else -> Rect(0, 440, 800, 480)
            }
            val swipe = BarWindow.GripSwipe(grip, view, 2f)
            val dx = (view.centerX() - grip.centerX()).compareTo(0)
            val dy = (view.centerY() - grip.centerY()).compareTo(0)
            fun starts(distance: Float) = swipe.starts(grip.centerX() + dx * distance, grip.centerY() + dy * distance)
            assertTrue(starts(20f + 62f))
            assertFalse(starts(20f + 66f))
            assertFalse(swipe.reveals(79f * dx, 79f * dy))
            assertFalse(swipe.reveals(-80f * dx, -80f * dy))
            assertFalse(swipe.reveals(100f * dy, 100f * dx))
            assertTrue(swipe.reveals(80f * dx, 80f * dy))
        }
    }

    @Test
    fun gripStaysOpenForFiveSecondsFromLastUse() {
        val main = shadowOf(Looper.getMainLooper())
        val scope = CoroutineScope(Dispatchers.Main)
        try {
            val grip = BarWindow.GripReveal(scope)
            assertFalse(grip.visible)
            grip.reveal()
            assertTrue(grip.visible)
            main.idleFor(Duration.ofSeconds(4))
            grip.reveal()
            main.idleFor(Duration.ofMillis(4_999))
            assertTrue(grip.visible)
            main.idleFor(Duration.ofMillis(1))
            assertFalse(grip.visible)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun launcherIsExcludedFromRecents() {
        val home = ComponentName(context, "io.github.cfraz89.slipstream.launcher.HomeActivity")
        val info = context.packageManager.getActivityInfo(home, 0)
        assertTrue(info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
    }
}
