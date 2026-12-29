package io.github.cfraz89.slipstream

import android.app.Activity
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Rect
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.PixelCopy
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.cfraz89.slipstream.launcher.AppRepository
import io.github.cfraz89.slipstream.launcher.HomeActivity
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.ShortcutStore
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Home on a display opened as a session opens it, from the shell server's display service in this
 * process, [APP] the first favourite. Each test starts on the dash with no app under it.
 */
class HomeDisplay : ExternalResource() {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context get() = instrumentation.targetContext

    fun sh(script: String): String {
        val (out, input) = instrumentation.uiAutomation.executeShellCommandRw("sh")
        ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write("$script\n".toByteArray()) }
        return ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes().decodeToString() }
    }

    fun waitFor(what: String, timeoutMs: Long = 20_000, check: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (!check()) {
            if (SystemClock.uptimeMillis() > end) {
                throw AssertionError("Timed out waiting for $what\n${HomeDash.state} ${Dash.seen}\n${sh("am stack list")}")
            }
            Thread.sleep(100)
        }
    }

    /** [pkg]'s visible task on the display, by its bounds. */
    fun bounds(pkg: String): Rect? {
        val display = Shell.displayId ?: return null
        var onDisplay = false
        for (line in sh("am stack list").lines()) {
            if (line.startsWith("RootTask")) onDisplay = "displayId=$display " in line
            if (!onDisplay || !line.contains(" $pkg/") || !line.contains("visible=true")) continue
            val (l, t, r, b) = BOUNDS.find(line)?.destructured ?: continue
            return Rect(l.toInt(), t.toInt(), r.toInt(), b.toInt())
        }
        return null
    }

    fun taskVisible(component: String) = sh("am stack list").lineSequence().any {
        it.contains("$component ") && "visible=true" in it
    }

    /** Whether one of home's windows over apps fills exactly [rect] of the display. */
    fun showsAt(rect: Rect) = windowAt(rect) != null

    private fun windowAt(rect: Rect) = WindowInspector.getGlobalWindowViews().firstOrNull {
        val at = IntArray(2).also(it::getLocationOnScreen)
        it.display?.displayId == HomeBars.current?.displayId && it.isShown &&
            (it.layoutParams as? WindowManager.LayoutParams)?.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY &&
            Rect(at[0], at[1], at[0] + it.width, at[1] + it.height) == rect
    }

    /** The colour drawn halfway down the left edge of home's window at [rect]; null without one. */
    fun drawnAt(rect: Rect): Int? {
        val window = windowAt(rect) ?: return null
        val copied = LinkedBlockingQueue<PixelCopy.Result>()
        PixelCopy.request(PixelCopy.Request.Builder.ofWindow(window).build(), { it.run() }, copied::add)
        val copy = copied.poll(5, TimeUnit.SECONDS)?.takeIf { it.status == PixelCopy.SUCCESS } ?: return null
        return copy.bitmap.copy(Bitmap.Config.ARGB_8888, false).getPixel(2, rect.height() / 2)
    }

    override fun before() {
        assumeTrue("The bars are beside the display", DeviceDisplay.barsInDisplay)
        if (display == null) open()
        // The runner finishes each test's activities.
        waitFor("the last test's home to close") { !closing() }
        clear()
    }

    /** Home to the front, over any app. */
    fun clear() {
        DeviceDisplay.launchHome()
        waitFor("home") { !Dash.seen.covered && HomeDash.hosted && HomeBars.current != null }
        HomeDash.close()
        HomeDash.open()
    }

    private fun closing(): Boolean {
        var closing = false
        instrumentation.runOnMainSync { closing = activities().any { it.isFinishing } }
        return closing
    }

    /** On the main thread. */
    private fun activities(): List<Activity> {
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        return (Stage.entries - Stage.DESTROYED).flatMap(monitor::getActivitiesInStage)
    }

    /** Home closes between the sessions. */
    fun reconnectWithoutHome() {
        endSession()
        instrumentation.runOnMainSync { activities().filterIsInstance<HomeActivity>().forEach { it.finishAndRemoveTask() } }
        waitFor("home to be gone") { "$LAUNCHER " !in sh("am stack list") }
        show()
    }

    /** Once per run, as a session does. */
    private fun open() {
        sh("am force-stop $APP")
        startServer()
        ShortcutStore.setAll(context, listOf(launcher(APP)))
        show()
    }

    /** An app besides [APP]. */
    fun otherApp(): String {
        val installed = AppRepository.launchableApps(context).map { it.component.packageName }
        return OTHERS.first { it in installed }
    }

    fun launcher(app: String): ComponentName = context.packageManager.getLaunchIntentForPackage(app)!!.component!!

    /** Unless this install's is running; an earlier install's is replaced. */
    fun startServer() {
        if (Server.get() != null) return
        sh("pkill -f 'slipstream-serve[r]'")
        sh(ShellServer.command(context.applicationInfo.sourceDir, Server.token(context)))
        waitFor("the server") { Server.get() != null }
    }

    /** The session ends and another starts on the same device. */
    fun reconnect() {
        endSession()
        show()
    }

    /** PRIVATE takes whatever format the producer draws in. */
    private fun reader(width: Int = WIDTH, height: Int = HEIGHT) = ImageReader.newInstance(width, height, ImageFormat.PRIVATE, 2).apply {
        setOnImageAvailableListener({
            frames.incrementAndGet()
            it.acquireLatestImage()?.close()
        }, Handler(Looper.getMainLooper()))
    }

    /**
     * [block] in a session on a [width] by [height] device, which resizes the kept display, then in the usual one.
     * [between]: before that session.
     */
    fun onDevice(width: Int, height: Int, between: () -> Unit = {}, block: () -> Unit) {
        endSession()
        try {
            between()
            show(width, height)
            block()
        } finally {
            endSession()
            show()
        }
    }

    private fun endSession() {
        home?.run()
        display?.run()
        surface?.close()
    }

    private fun show(width: Int = WIDTH, height: Int = HEIGHT) {
        val reader = reader(width, height)
        display = Shell.open(reader.surface, width, height, DENSITY, LAUNCHER)
        assertNotNull("no display", display)
        surface = reader
        home = DeviceDisplay.showHome(context, Navbar.layout(context, Rect(0, 0, width, height)))
    }

    companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val DENSITY = 240
        /** The display has drawn. */
        val frames = AtomicInteger()
        const val APP = "com.android.settings"
        /** On every emulator image, one or another. */
        private val OTHERS = listOf(
            "com.google.android.deskclock", "com.google.android.contacts", "com.android.contacts", "com.android.camera2",
            "com.google.android.calendar",
        )
        const val LAUNCHER = "io.github.cfraz89.slipstream/io.github.cfraz89.slipstream.launcher.HomeActivity"
        val BOUNDS = Regex("""bounds=\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")
        private var display: Runnable? = null
        private var home: Runnable? = null
        private var surface: ImageReader? = null
    }
}
