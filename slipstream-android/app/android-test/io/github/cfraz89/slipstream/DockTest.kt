package io.github.cfraz89.slipstream

import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.cfraz89.slipstream.launcher.Prefs
import io.github.cfraz89.slipstream.launcher.SplitLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Home with an app docked beside a widget, opened as a session opens it; needs freeform support. */
@RunWith(AndroidJUnit4::class)
class DockTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private lateinit var reader: ImageReader
    private var close: Runnable? = null
    private var bars: Runnable? = null

    private fun sh(script: String): String {
        val (out, input) = instrumentation.uiAutomation.executeShellCommandRw("sh")
        ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write("$script\n".toByteArray()) }
        return ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes().decodeToString() }
    }

    private fun waitFor(what: String, timeoutMs: Long = 20_000, check: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (!check()) {
            if (SystemClock.uptimeMillis() > end) throw AssertionError("Timed out waiting for $what\n${sh("am stack list")}")
            Thread.sleep(250)
        }
    }

    /** [DOCKED]'s task on the display, by its bounds. */
    private fun dockedBounds(): Rect? {
        val display = Shell.displayId ?: return null
        var onDisplay = false
        for (line in sh("am stack list").lines()) {
            if (line.startsWith("RootTask")) onDisplay = "displayId=$display " in line
            if (!onDisplay || !line.contains(" $DOCKED/") || !line.contains("visible=true")) continue
            val (l, t, r, b) = BOUNDS.find(line)?.destructured ?: continue
            return Rect(l.toInt(), t.toInt(), r.toInt(), b.toInt())
        }
        return null
    }

    @Before
    fun open() {
        assumeTrue("no freeform support", Variant.barsInDisplay(context))
        sh("pkill -f 'slipstream-serve[r]'; am force-stop $DOCKED")
        sh(ShellServer.command(context.applicationInfo.sourceDir, Server.token(context)))
        waitFor("the server") { Server.get() != null }

        Prefs.setSide(context, 0, DOCKED)
        Prefs.setSide(context, 1, Prefs.NOTIFICATIONS)
        Prefs.setSplitLayout(context, SplitLayout(stacked = false, share = 0.5f))

        reader = ImageReader.newInstance(WIDTH, HEIGHT, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(Looper.getMainLooper()))
        close = Shell.open(reader.surface, WIDTH, HEIGHT, DENSITY, LAUNCHER, LAUNCHER)
        assertNotNull("no display", close)
        bars = BarWindow.show(context, Navbar.layout(context, Rect(0, 0, WIDTH, HEIGHT)))
    }

    @After
    fun closeDisplay() {
        bars?.run()
        close?.run()
        Shell.unbind()
        if (::reader.isInitialized) reader.close()
        Prefs.resetLayout(context)
    }

    private fun awaitDocked(): Rect {
        var bounds: Rect? = null
        waitFor("$DOCKED in its dock") { dockedBounds()?.also { bounds = it }?.let(::inLeftPane) == true }
        return bounds!!
    }

    private fun inLeftPane(bounds: Rect) = !bounds.isEmpty && bounds.right <= WIDTH / 2 && bounds.width() < WIDTH / 2

    @Test
    fun theDockedAppOpensInItsPane() {
        awaitDocked()
        assertTrue("covers home", !Shell.coversHome())
    }

    @Test
    fun theDockedAppClosedWithBackReopensInItsPane() {
        val docked = awaitDocked()
        Shell.keysTo(DOCKED)
        Shell.active!!.key(KeyEvent.KEYCODE_BACK, true, 0)
        Shell.active!!.key(KeyEvent.KEYCODE_BACK, false, 0)
        waitFor("$DOCKED to close") { dockedBounds() == null }
        Shell.keysTo(null)
        waitFor("$DOCKED to reopen", REOPEN_WAIT_MS) { dockedBounds() != null }
        assertEquals(docked, awaitDocked())
    }

    @Test
    fun switchingToItFromTheTaskbarMakesItFullscreen() {
        awaitDocked()
        Variant.switchTo(context, DOCKED)
        waitFor("$DOCKED fullscreen") { dockedBounds()?.let { it.width() > WIDTH / 2 } == true }
        waitFor("home covered") { Shell.coversHome() }
    }

    companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val DENSITY = 240
        const val DOCKED = "com.android.settings"
        const val LAUNCHER = "io.github.cfraz89.slipstream/io.github.cfraz89.slipstream.launcher.HomeActivity"
        /** DisplayService's reopen gap, and then some. */
        const val REOPEN_WAIT_MS = 20_000L
        val BOUNDS = Regex("""bounds=\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")
    }
}
