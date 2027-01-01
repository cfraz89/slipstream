package io.github.cfraz89.slipstream

import android.app.Activity
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Rect
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_HOME
import android.view.PixelCopy
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.cfraz89.slipstream.launcher.AppRepository
import io.github.cfraz89.slipstream.launcher.DashKey
import io.github.cfraz89.slipstream.launcher.HomeActivity
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
import io.github.cfraz89.slipstream.launcher.ShortcutStore
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource
import java.io.ByteArrayInputStream
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Home on a display opened as a session opens it, from the shell server's display service in this
 * process, [APP] the first favourite. Each test starts on the dash with no app under it.
 */
class HomeDisplay(private val withBars: Boolean = true) : ExternalResource() {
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
                throw AssertionError("Timed out waiting for $what\n${HomeDash.state} ${Dash.seen}\n${windows()}\n${sh("am stack list")}")
            }
            Thread.sleep(100)
        }
    }

    private fun windows(): String {
        val bars = HomeBars.current
        val panels = bars?.panels.orEmpty().map { "${it.rect} hidden=${it.hidden.value} collapsed=${it.collapsed.value}" }
        val shown = WindowInspector.getGlobalWindowViews().map {
            val at = it.layoutParams as? WindowManager.LayoutParams
            "type=${at?.type} at=${at?.x},${at?.y} ${it.width}x${it.height} laid out for ${at?.width}x${at?.height} " +
                "shown=${it.isShown} display=${it.display?.displayId}"
        }
        return "Bars on ${bars?.displayId}: $panels\nWindows:\n${shown.joinToString("\n")}"
    }

    /** [pkg]'s visible task on [display], by its bounds. */
    fun bounds(pkg: String, display: Int? = Shell.displayId): Rect? {
        var onDisplay = false
        for (line in sh("am stack list").lines()) {
            if (line.startsWith("RootTask")) onDisplay = "displayId=$display " in line
            if (!onDisplay || !line.contains(" $pkg/") || !line.contains("visible=true")) continue
            val (l, t, r, b) = BOUNDS.find(line)?.destructured ?: continue
            return Rect(l.toInt(), t.toInt(), r.toInt(), b.toInt())
        }
        return null
    }

    /** [app]'s task's, on whichever display; null without one. */
    fun density(app: String): Int? = sh("am stack list").split("RootTask id=").drop(1)
        .firstOrNull { " $app/" in it }?.let { DPI.find(it)?.groupValues?.get(1)?.toInt() }

    fun taskVisible(component: String) = sh("am stack list").lineSequence().any {
        it.contains("$component ") && "visible=true" in it
    }

    /** Android kills an app that's sent keys while it has no focused window. */
    fun awaitKeys(pkg: String) = waitFor("$pkg to take keys") {
        sh("dumpsys window displays").substringAfter("mDisplayId=${Shell.displayId} ", "")
            .lineSequence().firstOrNull { "mCurrentFocus=" in it }.orEmpty().contains(" $pkg/")
    }

    /** Whether one of home's windows over apps fills exactly [rect] of the display. */
    fun showsAt(rect: Rect) = windowAt(rect, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) != null

    /** Whether home, in front with the dash open on it, fills exactly [rect] of the display. */
    fun dashOnHomeAt(rect: Rect) =
        !HomeDash.covered && HomeDash.isOpen && windowAt(rect, WindowManager.LayoutParams.TYPE_BASE_APPLICATION) != null

    /** By layout params, as getLocationOnScreen lags on Android 14. */
    private fun windowAt(rect: Rect, type: Int) = WindowInspector.getGlobalWindowViews().firstOrNull {
        val at = it.layoutParams as? WindowManager.LayoutParams
        it.display?.displayId == HomeBars.current?.displayId && it.isShown &&
            at?.type == type && Rect(at.x, at.y, at.x + it.width, at.y + it.height) == rect
    }

    /** The colour drawn halfway down the left edge of home's window over apps at [rect], or of home itself; null without one. */
    fun drawnAt(rect: Rect): Int? {
        val window = windowAt(rect, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            ?: windowAt(rect, WindowManager.LayoutParams.TYPE_BASE_APPLICATION) ?: return null
        val copied = LinkedBlockingQueue<PixelCopy.Result>()
        PixelCopy.request(PixelCopy.Request.Builder.ofWindow(window).build(), { it.run() }, copied::add)
        val copy = copied.poll(5, TimeUnit.SECONDS)?.takeIf { it.status == PixelCopy.SUCCESS } ?: return null
        return copy.bitmap.copy(Bitmap.Config.ARGB_8888, false).getPixel(2, rect.height() / 2)
    }

    override fun before() {
        if (withBars) assumeTrue("The bars are beside the display", DeviceDisplay.barsInDisplay)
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

    /** Home closes between the sessions. [opening]: once it's up again, before the dash is told of the display. */
    fun reconnectWithoutHome(opening: () -> Unit = {}) {
        endSession()
        instrumentation.runOnMainSync { activities().filterIsInstance<HomeActivity>().forEach { it.finishAndRemoveTask() } }
        waitFor("home to be gone") { "$LAUNCHER " !in sh("am stack list") }
        show {
            waitFor("home") { HomeDash.hosted && HomeDash.isOpen }
            opening()
        }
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

    /** The device the dash's settings are for. */
    fun knownDevice(): String {
        if (DevicePrefs.current(context) == null) Profiles.global(context).edit().putString("last_unit", "AA:BB:CC:00:00:02").commit()
        return DevicePrefs.current(context)!!
    }

    /** [block] in a whole [Session] as [address], streaming to no device; [after] once it has ended. */
    fun inSession(address: String, after: () -> Unit = {}, block: () -> Unit) {
        endSession()
        // Else the phone remote it opens gets the permissions the real service starts with.
        SetupActions.settingUp = true
        // Open again once the session has the display.
        HomeDash.close()
        val ended = CountDownLatch(1)
        val bluetooth = context.getSystemService(BluetoothManager::class.java).adapter
        val socket = bluetooth.getRemoteDevice(address).createInsecureRfcommSocketToServiceRecord(UUID.randomUUID())
        val main = Handler(Looper.getMainLooper())
        val session = Session(
            context, main, IapChannel(socket, ByteArrayInputStream(ByteArray(0))), AccessoryWifi(context, main), {}, { ended.countDown() },
        )
        try {
            session.identified("Bike", null, null, null, null, null)
            session.controls(DPAD)
            session.startVideo(WIDTH, HEIGHT, 30, 0, 0, WIDTH, HEIGHT, false, DENSITY.toFloat())
            waitFor("the session") { Session.current === session && HomeDash.hosted && HomeDash.isOpen }
            block()
            session.ended(null)
            assertTrue("it didn't end", ended.await(10, TimeUnit.SECONDS))
            after()
        } finally {
            if (ended.count > 0) session.ended(null)
            ended.await(10, TimeUnit.SECONDS)
            show()
        }
    }

    /** What the switchgear sends, by [Input]'s codes. */
    fun key(code: Int, down: Boolean) = Switchgear.key(context, code, down)

    fun press(code: Int) {
        key(code, true)
        key(code, false)
    }

    /** Opens the dash over [APP], in the window a compose rule sees. */
    fun openOverApp() {
        DeviceDisplay.switchTo(context, APP)
        waitFor("$APP in front") { Dash.front == APP && !HomeDash.isOpen && HomeDash.covered }
        HomeDash.open()
    }

    /** By the menu bar at the side, into [section] once it has items. */
    fun openMenu(section: Section) {
        if (HomeDash.place == Place.Start(section)) return
        waitFor("$section in the menu bar", 10_000) {
            val from = HomeDash.place
            if (from == Place.OnMenu(section)) return@waitFor true
            // Not every device has a left button.
            if (from is Place.OnMenu) press(KEYCODE_DPAD_DOWN) else HomeDash.press(DashKey.OUT)
            waitFor("the next menu", 5_000) { HomeDash.place != from }
            false
        }
        waitFor("$section") {
            if (HomeDash.keys().of(section).isEmpty()) return@waitFor false
            if (HomeDash.place == Place.OnMenu(section)) press(KEYCODE_DPAD_CENTER)
            Thread.sleep(200)
            HomeDash.place == Place.Start(section)
        }
    }

    /** Down to the item named [name], and into it. */
    fun select(name: String) {
        waitFor("$name highlighted", 10_000) {
            val from = HomeDash.place
            if ((from as? Place.OnItem)?.key == name) return@waitFor true
            press(KEYCODE_DPAD_DOWN)
            waitFor("the next item", 5_000) { HomeDash.place != from }
            false
        }
        press(KEYCODE_DPAD_CENTER)
    }

    private fun endSession() {
        home?.run()
        display?.run()
        surface?.close()
    }

    private fun show(width: Int = WIDTH, height: Int = HEIGHT, opening: () -> Unit = {}) {
        val reader = reader(width, height)
        display = Shell.open(reader.surface, width, height, DENSITY, LAUNCHER)
        assertNotNull("no display", display)
        surface = reader
        opening()
        home = DeviceDisplay.showHome(context, Navbar.layout(context, Rect(0, 0, width, height)))
    }

    companion object {
        const val WIDTH = 1280
        const val HEIGHT = 720
        const val DENSITY = 240
        /** In `am stack list`. */
        val DPI = Regex(" ([0-9]+)dpi ")
        /** The display has drawn. */
        val frames = AtomicInteger()
        const val APP = "com.android.settings"
        /** On every emulator image, one or another. */
        private val OTHERS = listOf(
            "com.google.android.deskclock", "com.google.android.contacts", "com.android.contacts", "com.android.camera2",
            "com.google.android.calendar",
        )
        const val LAUNCHER = "io.github.cfraz89.slipstream/io.github.cfraz89.slipstream.launcher.HomeActivity"
        /** All that tests press, as it outlives its session. */
        private val DPAD = intArrayOf(
            KEYCODE_DPAD_UP, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_LEFT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER, KEYCODE_HOME, KEYCODE_BACK,
        )
        val BOUNDS = Regex("""bounds=\[(-?\d+),(-?\d+)]\[(-?\d+),(-?\d+)]""")
        private var display: Runnable? = null
        private var home: Runnable? = null
        private var surface: ImageReader? = null
    }
}
