package io.github.cfraz89.slipstream

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.WallpaperManager
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.content.AttributionSource
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Point
import android.graphics.Rect
import io.github.cfraz89.slipstream.aa.AndroidAuto
import android.hardware.HardwareBuffer
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.view.Display
import io.github.cfraz89.slipstream.hidden.ACTIVITY_TYPE_STANDARD
import io.github.cfraz89.slipstream.hidden.ActivityManager
import io.github.cfraz89.slipstream.hidden.ActivityTaskManager
import io.github.cfraz89.slipstream.hidden.ActivityThread
import io.github.cfraz89.slipstream.hidden.Hidden
import io.github.cfraz89.slipstream.hidden.HiddenApiException
import io.github.cfraz89.slipstream.hidden.HiddenBluetoothDevice
import io.github.cfraz89.slipstream.hidden.HiddenInputEvent
import io.github.cfraz89.slipstream.hidden.HiddenWallpaperManager
import io.github.cfraz89.slipstream.hidden.IActivityTaskManager
import io.github.cfraz89.slipstream.hidden.IWifiManager
import io.github.cfraz89.slipstream.hidden.IWindowManager
import io.github.cfraz89.slipstream.hidden.InputManagerGlobal
import io.github.cfraz89.slipstream.hidden.RootTaskInfo
import io.github.cfraz89.slipstream.hidden.TaskSnapshot
import io.github.cfraz89.slipstream.hidden.TaskSnapshotManager
import io.github.cfraz89.slipstream.hidden.WindowContainerTransaction
import io.github.cfraz89.slipstream.hidden.WindowContainerTransaction.Companion.addInsets
import io.github.cfraz89.slipstream.hidden.WindowContainerTransaction.Companion.toTop
import android.os.Binder
import android.os.IBinder
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.os.SystemClock
import android.system.Os
import android.util.Log
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.Surface
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Run as shell by [ShellServer]: creates the trusted display and injects input. */
class DisplayService(private val context: Context?) : IDisplayService.Stub() {

    private companion object {
        const val TAG = "slipstream"
        const val SHELL = "com.android.shell"
        const val LAUNCHER_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED

        // PUBLIC so the IME can show. No system decorations: the launcher has its own taskbar.
        const val FLAGS = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
            (1 shl 6) or // SUPPORTS_TOUCH
            (1 shl 8) or // DESTROY_CONTENT_ON_REMOVAL
            (1 shl 10) or // TRUSTED
            (1 shl 14) // OWN_FOCUS

        private const val SYSTEM_LOG_NAME = "slipstream-system.log"
        /** Out of the user's sight; reports read it through [systemLog]. */
        const val SYSTEM_LOG = "/data/local/tmp/$SYSTEM_LOG_NAME"
        private const val OLD_SYSTEM_LOG = "/sdcard/Download/$SYSTEM_LOG_NAME"
        val SYSTEM_LOG_SUFFIXES = listOf("", ".1", ".2", ".3")
        const val UPDATE_APK = "/data/local/tmp/slipstream-update.apk"

        /** Logged at info; everything else at warning. */
        val SYSTEM_LOG_TAGS = listOf(
            "slipstream", "AndroidRuntime", "ActivityManager", "ActivityTaskManager", "WindowManager",
            "PowerManagerService", "DisplayManagerService", "DisplayDeviceRepository",
            "KeyguardViewMediator", "WifiClientModeImpl", "WifiNetworkFactory",
            "WifiConnectivityManager", "WifiNative", "ConnectivityService", "BluetoothAdapter",
            "BluetoothManagerService", "AdapterService", "UserServiceManager", "MediaCodec",
            "CCodec",
            // DMD2 rescaling between displays.
            "DisplayMetricsGuard", "DisplayUtils",
        )

        /** ViewConfiguration's, which apps time long presses by. */
        const val REPEAT_TIMEOUT_MS = 400L
        const val REPEAT_DELAY_MS = 50L

        /** Above the 50 where Android counts a network bad and looks elsewhere. */
        const val CONNECTED_SCORE = 60
        const val WIFI_ON_MS = 5_000L
        const val WIFI_ON_POLL_MS = 500L
        const val ASSISTANT_WAIT_MS = 3_000L
        /** So an app that won't stay open isn't started over and over. */
        const val REOPEN_MS = 5_000L
        const val IMMERSIVE_MS = 1_000L
        const val MAX_RECENTS = 100
        const val USAGE_DAYS = 28L
        /** UserHandle.USER_CURRENT. */
        const val USER_CURRENT = -2
        /** TaskSnapshotManager.RESOLUTION_HIGH. */
        const val RESOLUTION_HIGH = 1
        /** "Window{hash u0 pkg/activity}". */
        val WINDOW_PACKAGE = Regex("""Window\{\w+ u\d+ ([\w.]+)/""")
        const val OP_LINGER_MS = 60_000L
        const val OP_RESTORE_MS = 250L
        const val BLOCKED_OP = "BLUETOOTH_CONNECT"
        val NIGHT_MODES = setOf("yes", "no", "auto", "custom_schedule", "custom_bedtime")
        val MAC = Regex("MAC: ([0-9a-fA-F:]{17})")

        /** The IME defaults to the phone's display. Needs INTERNAL_SYSTEM_WINDOW and a trusted display. */
        fun keyboardHere(displayId: Int) {
            try {
                Hidden.service<IWindowManager>("window", "android.view.IWindowManager")
                    .setDisplayImePolicy(displayId, 0 /* DISPLAY_IME_POLICY_LOCAL */)
            } catch (e: RuntimeException) {
                Log.w(TAG, "The keyboard stays on the phone", e)
            }
        }

        private val injector by lazy { InputManagerGlobal.getInstance() }

        /** The last event was refused although [mayInject]. */
        @Volatile private var refusedRegardless = false

        fun inject(event: InputEvent, displayId: Int) {
            Hidden.wrap<HiddenInputEvent>(event).setDisplayId(displayId)
            try {
                injector.injectInputEvent(event, 0 /* INJECT_INPUT_EVENT_MODE_ASYNC */)
                refusedRegardless = false
            } catch (e: SecurityException) {
                refusedRegardless = mayInject()
                throw e
            }
        }

        /** HyperOS and MIUI deny the shell this until Developer options' "USB debugging (Security settings)" is on. */
        private fun mayInject() = shellHas("android.permission.INJECT_EVENTS")

        private fun shellHas(permission: String) = ActivityManager.getService()
            .checkPermission(permission, Os.getpid(), Os.getuid()) == PackageManager.PERMISSION_GRANTED

        fun injectionBlocked() = refusedRegardless || !mayInject()

        fun run(vararg command: String): String {
            try {
                val process = ProcessBuilder(*command).redirectErrorStream(true).start()
                val out = String(process.inputStream.readBytes())
                process.waitFor()
                return out
            } catch (e: IOException) {
                // Arguments may hold a WiFi password.
                Log.w(TAG, "Could not run ${command[0]}", e)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            return ""
        }
    }

    private var display: VirtualDisplay? = null
    private var closeDevice: (() -> Unit)? = null
    /** Width, height, density. */
    private var size = Triple(0, 0, 0)
    private var awake: StayAwake? = null
    private var fingers = Fingers()
    private var systemLog: Process? = null
    /** Files of this size, or no log while zero; set by the app on connecting. */
    private var systemLogKb = 0

    init {
        SYSTEM_LOG_SUFFIXES.forEach { File(OLD_SYSTEM_LOG + it).delete() }
    }

    private val displayId get() = display?.display?.displayId

    override fun captureAudio(sampleRate: Int, channels: Int): ParcelFileDescriptor? =
        context?.let { ShellAudio.capture(it, sampleRate, channels) }

    override fun releaseAudio() = ShellAudio.release()

    override fun systemLog(part: Int): ParcelFileDescriptor? {
        val suffix = SYSTEM_LOG_SUFFIXES.getOrNull(part) ?: return null
        return try {
            ParcelFileDescriptor.open(File(SYSTEM_LOG + suffix), ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (e: FileNotFoundException) {
            null
        }
    }

    /** Detached: replacing the app ends this service with it. */
    override fun install(apk: ParcelFileDescriptor, reopen: String): Boolean {
        val file = File(UPDATE_APK)
        return try {
            ParcelFileDescriptor.AutoCloseInputStream(apk).use { input -> file.outputStream().use { input.copyTo(it) } }
            ProcessBuilder(
                "setsid", "sh", "-c",
                "pm install -r $UPDATE_APK; rm -f $UPDATE_APK; " +
                    "am start -a ${Intent.ACTION_MAIN} -c ${Intent.CATEGORY_LAUNCHER} -n $reopen",
            ).redirectErrorStream(true).redirectOutput(File("/dev/null")).start()
            true
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't start the install", e)
            file.delete()
            false
        }
    }

    @Synchronized
    override fun setSystemLog(on: Boolean, fileKb: Int) {
        systemLogKb = if (on) fileKb else 0
        startSystemLog()
    }

    @Synchronized
    override fun clearSystemLog() {
        stopSystemLog()
        SYSTEM_LOG_SUFFIXES.forEach { File(SYSTEM_LOG + it).delete() }
        startSystemLog()
    }

    override fun systemLogSize(): Long = SYSTEM_LOG_SUFFIXES.sumOf { File(SYSTEM_LOG + it).length() }

    private fun stopSystemLog() {
        systemLog?.destroy()
        systemLog = null
        // A previous service's logcat outlives it; two writers would rotate over each other.
        run("pkill", "-f", SYSTEM_LOG_NAME)
    }

    /** System logs the app can't read itself, in [SYSTEM_LOG_SUFFIXES]' files of [systemLogKb]. */
    private fun startSystemLog() {
        stopSystemLog()
        if (systemLogKb <= 0) return
        try {
            val command = listOf(
                "logcat", "-b", "main,system,crash", "-v", "time", "-T", "1",
                "-f", SYSTEM_LOG, "-r", systemLogKb.toString(), "-n", (SYSTEM_LOG_SUFFIXES.size - 1).toString(), "*:W",
            ) + SYSTEM_LOG_TAGS.map { "$it:I" }
            systemLog = ProcessBuilder(command).start()
        } catch (e: IOException) {
            Log.w(TAG, "No system log", e)
        }
    }

    /** The display service checks the caller's package against its uid. */
    private fun shellContext(): Context = object : ContextWrapper(context) {
        override fun getPackageName() = SHELL

        override fun getOpPackageName() = SHELL
    }

    @Synchronized
    override fun create(surface: Surface, width: Int, height: Int, density: Int): Int {
        release()
        return try {
            // A VirtualDevice display stays awake and unlocked with the phone's screen off.
            val device = VirtualDevices(shellContext()).create("slipstream", width, height, density, surface, FLAGS)
            closeDevice = device?.close
            val created = device?.display ?: Hidden.new(DisplayManager::class.java, shellContext())
                .createVirtualDisplay("slipstream", width, height, density, surface, FLAGS)
            Log.i(TAG, if (device != null) "Display from a VirtualDevice" else "Display in the phone's display group")
            display = created
            size = Triple(width, height, density)
            fingers = Fingers()
            val id = created.display.displayId
            Log.i(TAG, "Display $id at ${width}x$height, ${density}dpi")
            awake = StayAwake(shellContext()).also { it.start() }
            keyboardHere(id)
            id
        } catch (e: RuntimeException) {
            Log.e(TAG, "Could not create a display", e)
            -1
        }
    }

    @Synchronized
    override fun resume(surface: Surface, width: Int, height: Int, density: Int): Int {
        val d = display ?: return -1
        return try {
            if (size != Triple(width, height, density)) {
                d.resize(width, height, density)
                size = Triple(width, height, density)
            }
            d.surface = surface
            fingers = Fingers()
            awake = StayAwake(shellContext()).also { it.start() }
            Log.i(TAG, "Display ${d.display.displayId} resumed at ${width}x$height, ${density}dpi")
            d.display.displayId
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not resume the display", e)
            release()
            -1
        }
    }

    private data class AppProcess(val name: String, val pid: Int)

    /** The front app's between sessions, when Android may end it. */
    private var left: AppProcess? = null

    /** Null with home in front. */
    private fun frontProcess(id: Int): AppProcess? {
        val app = task(id) { it.topActivityType == ACTIVITY_TYPE_STANDARD }?.topActivity?.takeIf { it.packageName != APP_ID } ?: return null
        return try {
            val name = shellContext().packageManager.getActivityInfo(app, 0).processName
            processes().firstOrNull { it.name == name }
        } catch (e: PackageManager.NameNotFoundException) {
            Log.w(TAG, "No process for $app", e)
            null
        }
    }

    private fun processes(): List<AppProcess> =
        shellContext().getSystemService(android.app.ActivityManager::class.java).runningAppProcesses.orEmpty()
            .map { AppProcess(it.processName, it.pid) }

    @Synchronized
    override fun appEnded(): Boolean {
        val app = left ?: return false
        left = null
        return (app !in processes()).also { if (it) Log.w(TAG, "${app.name} ended since the last session") }
    }

    /** Kept for the next session. */
    @Synchronized
    override fun detach() {
        val d = display ?: return
        left = frontProcess(d.display.displayId)
        d.surface = null
        awake?.stop()
        awake = null
        Log.i(TAG, "Display ${d.display.displayId} detached, kept for the next session")
    }

    @Synchronized
    override fun touch(action: Int, pointer: Int, x: Float, y: Float) {
        val id = displayId ?: return
        val event = fingers.event(action, pointer, x, y) ?: return
        try {
            inject(event, id)
        } catch (e: RuntimeException) {
            stats.refused()
            Log.w(TAG, "Could not inject a touch", e)
        } finally {
            event.recycle()
        }
    }

    private val stats = ServerStats()

    override fun workload(): String =
        "${stats.take()}, display in ${if (closeDevice != null) "its own" else "the phone's"} group"

    override fun allowNotificationListener(component: String) {
        run("cmd", "notification", "allow_listener", component)
    }

    /** Down times by key, so a release spans its press. */
    private val downAt = HashMap<Int, Long>()

    /** Injected keys get no repeats from the system, so apps never see a long press without these. */
    private val repeater = Executors.newSingleThreadScheduledExecutor()
    private val repeats = HashMap<Int, ScheduledFuture<*>>()

    /** As the virtual keyboard, which Android labels every injected key with. */
    private fun injectKey(id: Int, code: Int, down: Boolean, meta: Int) {
        repeats.remove(code)?.cancel(false)
        val now = SystemClock.uptimeMillis()
        val pressed = if (down) now.also { downAt[code] = it } else downAt.remove(code) ?: now
        val sent = injectKeyEvent(id, keyEvent(pressed, now, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code, 0, meta, 0))
        if (!sent || !down) return
        var count = 0
        repeats[code] = repeater.scheduleWithFixedDelay({
            synchronized(this) {
                // The display closed under the press.
                if (displayId != id || downAt[code] != pressed) {
                    repeats.remove(code)?.cancel(false)
                    return@synchronized
                }
                count++
                val flags = if (count == 1) KeyEvent.FLAG_LONG_PRESS else 0
                injectKeyEvent(id, keyEvent(pressed, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, code, count, meta, flags))
            }
        }, REPEAT_TIMEOUT_MS, REPEAT_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    private fun keyEvent(pressed: Long, at: Long, action: Int, code: Int, repeat: Int, meta: Int, flags: Int) = KeyEvent(
        pressed, at, action, code, repeat, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_KEYBOARD,
    )

    private fun injectKeyEvent(id: Int, event: KeyEvent): Boolean = try {
        inject(event, id)
        true
    } catch (e: RuntimeException) {
        Log.w(TAG, "Key ${event.keyCode} lost", e)
        false
    }

    @Synchronized
    override fun key(code: Int, down: Boolean, meta: Int) {
        val id = displayId ?: return
        injectKey(id, code, down, meta)
    }

    @Synchronized
    override fun launch(component: String) = start(component)

    override fun launchExitingOnBack(component: String) =
        start(component, "--ez", "io.github.cfraz89.slipstream.EXIT_ON_BACK", "true")

    /** Our bars' [frames], as [AppInsets] gives them. Apps hiding the system bars fill [immersive] instead, if any. */
    private class Bars(val home: String, val frames: Map<Int, Rect>, val whole: Rect, val immersive: Rect?)

    @Volatile private var bars: Bars? = null
    /** Packages whose windows hide the system bars. */
    @Volatile private var immersive: Set<String> = emptySet()
    /** Those of [immersive] last seen without hiding them, as while an app starts its activity again at a new size. */
    private var leaving: Set<String> = emptySet()
    private var immersiveAt = 0L
    /** When each app still to come up was last launched here. */
    private val launched = ConcurrentHashMap<String, Long>()
    /** Each task's frames, as last set. On [repeater]. */
    private val insets = HashMap<Int, Map<Int, Rect>>()
    private val insetsOwner = Binder()

    @Synchronized
    override fun setApps(apps: IntArray, home: String, immersive: IntArray) {
        val id = displayId ?: return
        val mode = display?.display?.mode ?: return
        val whole = Rect(0, 0, mode.physicalWidth, mode.physicalHeight)
        fun IntArray.rect() = takeIf { it.size == 4 }?.let { (left, top, right, bottom) -> Rect(left, top, right, bottom) }
        bars = Bars(home, AppInsets.frames(whole, apps.rect() ?: whole), whole, immersive.rect())
        // Desktop windowing may make it freeform.
        run("cmd", "window", "set-display-windowing-mode", "-d", id.toString(), "1")
        seenWatch?.look()
    }

    private val appTasks by lazy { AppTasks(repeater) { displayId } }

    override fun setAppDensities(apps: Array<String>, densities: IntArray) = appTasks.setDensities(apps.zip(densities.toList()).toMap())

    /** Keeps apps clear of our bars, including tasks they open. */
    private fun insetTasks(atm: IActivityTaskManager, bars: Bars, tasks: List<RootTaskInfo>) {
        val from = SystemClock.uptimeMillis()
        try {
            refreshImmersive(bars, tasks.firstOrNull { it.visible }, tasks.mapNotNull { it.baseActivity?.packageName }.toSet())
            insets.keys.retainAll(tasks.map { it.taskId }.toSet())
            for (task in tasks) {
                val app = task.baseActivity ?: continue
                if (task.topActivityType != ACTIVITY_TYPE_STANDARD || app.flattenToString() == bars.home) continue
                inset(atm, task, if (app.packageName in immersive) emptyMap() else bars.frames)
            }
            // They ignore insets.
            val short = bars.immersive?.takeIf { it != bars.whole }
            appTasks.setImmersive(short?.takeIf { immersive.isNotEmpty() }?.let { ImmersiveApps(immersive, it, bars.home) })
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't inset the display's tasks", e)
        } finally {
            stats.checked(SystemClock.uptimeMillis() - from)
        }
    }

    private fun inset(atm: IActivityTaskManager, task: RootTaskInfo, frames: Map<Int, Rect>) {
        val last = insets[task.taskId].orEmpty()
        if (last == frames) return
        val wct = WindowContainerTransaction.new()
        (last.keys - frames.keys).forEach { wct.removeInsetsSource(task.token, insetsOwner, 0, it) }
        frames.forEach { (type, frame) -> wct.addInsets(task.token, insetsOwner, type, frame) }
        atm.getWindowOrganizerController().applyTransaction(wct)
        insets[task.taskId] = frames
    }

    /** For [top]'s apps, at most every [IMMERSIVE_MS]; the others [running] stay as last seen. */
    private fun refreshImmersive(bars: Bars, top: RootTaskInfo?, running: Set<String>) {
        if (bars.immersive == null || bars.frames.isEmpty()) {
            immersive = emptySet()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now - immersiveAt < IMMERSIVE_MS) return
        immersiveAt = now
        val apps = setOfNotNull(top?.baseActivity?.packageName, top?.topActivity?.packageName) - APP_ID
        val hiding = apps.filter(::hidesBars).toSet()
        val left = (immersive intersect apps) - hiding
        immersive = (immersive intersect running) - (left intersect leaving) + hiding
        leaving = left
    }

    /** From the bar visibility its windows on the display request. A dump holds the window manager's lock, so only [app]'s. */
    private fun hidesBars(app: String): Boolean {
        val here = "mDisplayId=$displayId "
        var its = false
        for (line in run("dumpsys", "window", app).lineSequence()) {
            val t = line.trim()
            if (t.startsWith("Window #")) {
                its = WINDOW_PACKAGE.find(t)?.groupValues?.get(1) == app
            } else if (t.startsWith("mDisplayId=")) {
                its = its && t.startsWith(here)
            } else if (its && t.startsWith("Requested non-default-visibility types:") && "navigationBars" in t) {
                return true
            }
        }
        return false
    }

    private fun start(component: String, vararg extras: String) {
        val id = displayId ?: return
        val target = resolve(component) ?: return
        keepLooks(id)
        // An existing task on the phone would take the launch there.
        ComponentName.unflattenFromString(target)?.let { moveOver(it.packageName, id) }
        if (target == bars?.home && extras.isEmpty()) {
            val home = task(id) { it.baseActivity?.flattenToString() == target }
            if (home != null && raise(home)) return
        }
        val out = run("am", "start", "--display", id.toString(), "-n", target, *extras)
        if ("Error" in out || "Warning" in out) Log.w(TAG, "Launching $target: ${out.trim()}")
    }

    /** "pkg/class", resolving a bare package to its first launcher activity; null if it has none. */
    private fun resolve(component: String): String? {
        if ("/" in component) return component
        // Several launcher activities pick the first, as a launch intent does.
        val found = run(
            "cmd", "package", "query-activities", "--brief", "-a", "android.intent.action.MAIN",
            "-c", "android.intent.category.LAUNCHER", component,
        )
        return found.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("$component/") }
            ?: null.also { Log.w(TAG, "No launcher activity in ${found.trim()}") }
    }

    /** Moves [app]'s full-screen tasks from the phone to the display. */
    private fun moveOver(app: String, id: Int) {
        // Slipstream's own screens belong on the phone.
        if (app == APP_ID) return
        try {
            val atm = ActivityTaskManager.getService()
            for (task in atm.getAllRootTaskInfosOnDisplay(Display.DEFAULT_DISPLAY)) {
                // WINDOWING_MODE_UNDEFINED or FULLSCREEN.
                if (task.baseActivity?.packageName != app || task.getWindowingMode() > 1) continue
                if (task.topActivityType != ACTIVITY_TYPE_STANDARD || MinMode.has(task)) continue
                atm.moveRootTaskToDisplay(task.taskId, id)
                Log.i(TAG, "Moved $app over from the phone")
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't move $app over", e)
        }
    }

    /** As the app icon does: an open task comes to the front as it was. */
    override fun launchOnPhone(component: String) {
        run(
            "am", "start", "--display", "0", "-a", Intent.ACTION_MAIN, "-c", Intent.CATEGORY_LAUNCHER,
            "-f", LAUNCHER_FLAGS.toString(), "-n", component,
        )
    }

    /** The assistant opens on the phone; its activity is unexported, so it's moved over once up. */
    override fun voice() {
        val id = displayId ?: return
        val assistant = ComponentName.unflattenFromString(run("settings", "get", "secure", "assistant").trim())
            ?.packageName ?: return
        run("input", "-d", "0", "keyevent", "KEYCODE_ASSIST")
        Thread {
            val deadline = SystemClock.elapsedRealtime() + ASSISTANT_WAIT_MS
            while (SystemClock.elapsedRealtime() < deadline) {
                if (moveTopOver(assistant, id)) return@Thread
                SystemClock.sleep(100)
            }
            Log.w(TAG, "The assistant didn't open on the phone")
        }.start()
    }

    /** Moves the phone's top task over if [app] owns it. */
    @Synchronized
    private fun moveTopOver(app: String, id: Int): Boolean = try {
        val atm = ActivityTaskManager.getService()
        val top = atm.getAllRootTaskInfosOnDisplay(Display.DEFAULT_DISPLAY).firstOrNull()
        if (top != null && top.topActivity?.packageName == app) {
            atm.moveRootTaskToDisplay(top.taskId, id)
            Log.i(TAG, "Moved the assistant over from the phone")
            true
        } else {
            false
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "Couldn't move the assistant over", e)
        true
    }

    override fun hasTask(component: String): Boolean {
        val id = displayId ?: return false
        val wanted = ComponentName.unflattenFromString(component)
        return task(id) { it.baseActivity == wanted } != null
    }

    override fun snapshot(pkg: String): HardwareBuffer? {
        val task = displayId?.let { id -> task(id) { it.baseActivity?.packageName == pkg } }
        if (task?.isVisible == true) keepLook(task)
        return task?.let { looks[it.taskId] }?.buffer()
    }

    override fun phoneSnapshot(pkg: String) = recentLook(pkg)?.buffer()

    private fun TaskSnapshot.buffer() =
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.BAKLAVA) wrapToBitmap()?.hardwareBuffer else getHardwareBuffer()

    override fun mostUsed(): Array<String> = try {
        val now = System.currentTimeMillis()
        Hidden.new(UsageStatsManager::class.java, shellContext(), Hidden.binder(Context.USAGE_STATS_SERVICE, "android.app.usage.IUsageStatsManager"))
            .queryAndAggregateUsageStats(now - TimeUnit.DAYS.toMillis(USAGE_DAYS), now).values
            .filter { it.totalTimeInForeground > 0 }.sortedByDescending { it.totalTimeInForeground }
            .map { it.packageName }.toTypedArray()
    } catch (e: RuntimeException) {
        Log.w(TAG, "No app usage", e)
        emptyArray()
    }

    /** From the phone's recents, which outlive the app and a restart. */
    private fun recentLook(pkg: String): TaskSnapshot? = try {
        val atm = ActivityTaskManager.getService()
        atm.getRecentTasks(MAX_RECENTS, android.app.ActivityManager.RECENT_IGNORE_UNAVAILABLE, USER_CURRENT).getList()
            .filter { it.baseIntent.component?.packageName == pkg }
            .firstNotNullOfOrNull { task ->
                val look = if (Build.VERSION.SDK_INT > Build.VERSION_CODES.BAKLAVA) {
                    TaskSnapshotManager.getInstance().getTaskSnapshot(task.taskId, RESOLUTION_HIGH)
                } else {
                    try {
                        atm.getTaskSnapshot(task.taskId, false)
                    } catch (_: HiddenApiException) {
                        atm.getTaskSnapshot(task.taskId, false, false)
                    }
                }
                look?.takeIf { it.isRealSnapshot() }
            }
    } catch (e: RuntimeException) {
        Log.w(TAG, "No recent look of $pkg", e)
        null
    }

    /** By task id. Android's are only of apps its transitions covered. */
    private val looks = ConcurrentHashMap<Int, TaskSnapshot>()

    /** Before an app covers those on [display]. */
    private fun keepLooks(display: Int) {
        val tasks = try {
            appTasks.on(display)
        } catch (e: RuntimeException) {
            Log.w(TAG, "No tasks on display $display", e)
            return
        }
        looks.keys.retainAll(tasks.map { it.taskId }.toSet())
        tasks.firstOrNull { it.isVisible }?.takeIf { it.baseActivity?.packageName != APP_ID }?.let(::keepLook)
    }

    private fun keepLook(task: RootTaskInfo) {
        try {
            val look = when {
                Build.VERSION.SDK_INT > Build.VERSION_CODES.BAKLAVA ->
                    TaskSnapshotManager.getInstance().takeTaskSnapshot(task.taskId, false)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                    ActivityTaskManager.getService().takeTaskSnapshot(task.taskId, false)
                else -> ActivityTaskManager.getService().takeTaskSnapshot(task.taskId)
            }?.takeIf { it.isRealSnapshot() }
            if (look != null) looks[task.taskId] = look else looks.remove(task.taskId)
        } catch (e: RuntimeException) {
            Log.w(TAG, "No snapshot of ${task.baseActivity}", e)
        }
    }

    @Volatile private var seenWatch: SeenWatch? = null
    /** On [repeater]. */
    private var nextLook: ScheduledFuture<*>? = null

    @Synchronized
    override fun watchSeen(listener: ISeenListener?) {
        seenWatch?.stop()
        seenWatch = listener?.let { SeenWatch(repeater, ::look, it) }?.also { it.start() }
    }

    /** What's on the display, with its apps kept clear of our bars. */
    private fun look(): Seen {
        val id = displayId ?: return Seen()
        val atm = ActivityTaskManager.getService()
        bringBack(atm, id)
        val tasks = appTasks.on(id)
        val bars = bars
        if (bars != null) insetTasks(atm, bars, tasks)
        val seen = Seen.of(tasks, immersive)
        launched.keys -= seen.recent.toSet()
        nextLook?.cancel(false)
        // Nothing announces an app hiding the system bars.
        nextLook = if (bars?.immersive != null && seen.covered) {
            repeater.schedule({ seenWatch?.look() }, IMMERSIVE_MS, TimeUnit.MILLISECONDS)
        } else {
            null
        }
        return seen
    }

    /** [MinMode.atRisk] when last looked at, with the display's [front] task. */
    private class AtRisk(val tasks: Set<Int>, val front: Int?)

    /** Null between sessions. On [repeater]. */
    private var atRisk: AtRisk? = null

    /** Takes back what leaving [MinMode] took to the phone, with the same task in front as before. */
    private fun bringBack(atm: IActivityTaskManager, id: Int) {
        val before = atRisk
        atRisk = null
        if (display?.surface == null) return
        try {
            // Read before the phone's, so a task moving there is never in neither.
            val here = appTasks.on(id)
            val (taken, phone) = atm.getAllRootTaskInfosOnDisplay(Display.DEFAULT_DISPLAY).partition { it.taskId in before?.tasks.orEmpty() }
            for (task in taken) {
                atm.moveRootTaskToDisplay(task.taskId, id)
                Log.i(TAG, "Took ${task.baseActivity?.packageName} back from the phone's power saving screen")
            }
            if (taken.isNotEmpty()) task(id) { it.taskId == before?.front }?.let { raise(it) }
            val device = if (taken.isEmpty()) here else appTasks.on(id)
            atRisk = AtRisk(MinMode.atRisk(phone, device), device.firstOrNull()?.taskId)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't check for a power saving screen", e)
        }
    }

    /** Moves the app's tasks over first, or the launch would resume it on the phone. */
    @Synchronized
    override fun bringOver(component: String) = open(component)

    private fun task(id: Int, match: (RootTaskInfo) -> Boolean): RootTaskInfo? = try {
        appTasks.on(id).firstOrNull(match)
    } catch (e: RuntimeException) {
        Log.w(TAG, "No tasks on display $id", e)
        null
    }

    /** Whether [task] came to the top. */
    private fun raise(vararg tasks: RootTaskInfo): Boolean = try {
        ActivityTaskManager.getService().getWindowOrganizerController()
            .applyTransaction(WindowContainerTransaction.new().apply { for (task in tasks) toTop(task.token) })
        true
    } catch (e: RuntimeException) {
        Log.w(TAG, "Couldn't raise ${tasks.map { it.baseActivity }}", e)
        false
    }

    /** [app] to the top with home next, for the dash to be there as it closes. */
    private fun raiseOverHome(app: RootTaskInfo): Boolean {
        val home = displayId?.let { id -> task(id) { it.baseActivity?.flattenToString() == bars?.home } }
        return raise(*listOfNotNull(home, app).toTypedArray())
    }

    /** Raises the app's task here if it has one. */
    private fun open(component: String) {
        val id = displayId ?: return
        val target = resolve(component) ?: return
        val app = ComponentName.unflattenFromString(target)?.packageName ?: return
        keepLooks(id)
        moveOver(app, id)
        val task = task(id) {
            it.baseActivity?.packageName == app && it.baseActivity?.flattenToString() != bars?.home && !MinMode.has(it)
        }
        val now = SystemClock.uptimeMillis()
        when (Opening.of(task != null, launched[app], now, REOPEN_MS)) {
            Opening.STARTING -> return
            Opening.RAISE -> if (task != null && raiseOverHome(task)) return
            Opening.LAUNCH -> {}
        }
        launched[app] = now
        // NEW_TASK | RESET_TASK_IF_NEEDED, as a launcher does; full screen also exits PiP.
        run(
            "am", "start", "--display", id.toString(), "--windowingMode", "1", "-f", "0x10200000",
            "-a", "android.intent.action.MAIN", "-c", "android.intent.category.LAUNCHER", "-n", target,
        )
        task(id) { true }?.takeIf { it.baseActivity?.packageName == app }?.let(::raiseOverHome)
    }

    override fun disconnectDevice(address: String) = onDevice(address, "disconnect") { Hidden.wrap<HiddenBluetoothDevice>(it).disconnect() }

    override fun connectDevice(address: String) = onDevice(address, "connect") {
        val device = Hidden.wrap<HiddenBluetoothDevice>(it)
        if (device.isConnected()) BluetoothStatusCodes.SUCCESS else device.connect()
    }

    /** No [name] is its own one: Android 17 throws on a null alias. */
    @SuppressLint("MissingPermission")
    override fun nameDevice(address: String, name: String?) = onDevice(address, "name") { it.setAlias(name ?: it.name) }

    override fun unpairDevice(address: String) = onDevice(address, "unpair") {
        if (Hidden.wrap<HiddenBluetoothDevice>(it).removeBond()) BluetoothStatusCodes.SUCCESS else BluetoothStatusCodes.ERROR_UNKNOWN
    }

    private fun onDevice(address: String, what: String, call: (BluetoothDevice) -> Int): Boolean = try {
        val status = shellAdapter()?.let { call(it.getRemoteDevice(address)) }
        if (status != BluetoothStatusCodes.SUCCESS) Log.w(TAG, "Couldn't $what $address: ${status ?: "no adapter"}")
        status == BluetoothStatusCodes.SUCCESS
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't $what $address", e)
        false
    }

    /** Bluetooth's service lookup is only set up in app processes. */
    private val mainlineModules by lazy {
        try {
            ActivityThread.initializeMainlineModules()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't set up mainline modules", e)
        }
    }

    /** As the shell, which Bluetooth checks the caller's uid against. */
    private fun shellAdapter(): BluetoothAdapter? {
        mainlineModules
        val shell = AttributionSource.Builder(android.os.Process.myUid()).setPackageName(SHELL).build()
        val ctx = object : ContextWrapper(context) {
            override fun getAttributionSource() = shell

            // BluetoothManager takes its attribution from this.
            override fun createDeviceContext(deviceId: Int): Context = this
        }
        return Hidden.new(BluetoothManager::class.java, ctx).adapter
    }

    /** Android resets a runtime permission's op as it syncs permissions, mostly after a boot or an install. */
    private inner class BlockHold(val how: AndroidAutoBlock) : AppOpsManager.OnOpChangedListener {
        override fun onOpChanged(op: String?, packageName: String?) {
            repeater.schedule({ restore(this) }, OP_RESTORE_MS, TimeUnit.MILLISECONDS)
        }
    }

    private val blockLock = Any()
    private var blockHold: BlockHold? = null
    /** Refused although the shell has the permission. */
    private var refusedBlocks = emptySet<AndroidAutoBlock>()
    private val appOps by lazy { context?.getSystemService(AppOpsManager::class.java) }

    override fun androidAutoBlock(): String = synchronized(blockLock) {
        fun may(how: AndroidAutoBlock, permission: String) = how !in refusedBlocks && shellHas(permission)
        AndroidAutoBlock.of(
            maySetOps = may(AndroidAutoBlock.BLUETOOTH, "android.permission.MANAGE_APP_OPS_MODES"),
            mayDisable = may(AndroidAutoBlock.DISABLE, "android.permission.CHANGE_COMPONENT_ENABLED_STATE"),
        ).name
    }

    private fun hold(next: BlockHold?) {
        blockHold?.let { appOps?.stopWatchingMode(it) }
        blockHold = next
        if (next?.how == AndroidAutoBlock.BLUETOOTH) {
            appOps?.startWatchingMode("android:${BLOCKED_OP.lowercase()}", AndroidAuto.PACKAGE, next)
        }
    }

    private fun restore(hold: BlockHold) = synchronized(blockLock) {
        if (blockHold !== hold) return
        val op = run("appops", "get", "--user", "current", "--uid", AndroidAuto.PACKAGE, BLOCKED_OP)
        if ("ignore" !in op.lineSequence().first()) setBlocked(hold.how, true)
    }

    override fun blockAndroidAuto(how: String, holder: IBinder): Boolean = synchronized(blockLock) {
        val block = AndroidAutoBlock.valueOf(how)
        val before = blockHold
        val hold = BlockHold(block)
        // Watching first, as Android may reset it as soon as it's set.
        hold(hold)
        if (!setBlocked(block, true)) {
            hold(before)
            refusedBlocks += block
            return false
        }
        // Late enough for a restarted app to hold it again first.
        val died = IBinder.DeathRecipient { repeater.schedule({ letGo(hold) }, OP_LINGER_MS, TimeUnit.MILLISECONDS) }
        try {
            holder.linkToDeath(died, 0)
        } catch (e: RemoteException) {
            died.binderDied()
        }
        true
    }

    override fun unblockAndroidAuto(how: String): Boolean = synchronized(blockLock) {
        val block = AndroidAutoBlock.valueOf(how)
        val done = setBlocked(block, false)
        if (done && blockHold?.how == block) hold(null)
        done
    }

    private fun letGo(hold: BlockHold) = synchronized(blockLock) {
        if (blockHold === hold) unblockAndroidAuto(hold.how.name)
    }

    private fun setBlocked(how: AndroidAutoBlock, blocked: Boolean): Boolean = when (how) {
        AndroidAutoBlock.BLUETOOTH -> setAppOp(AndroidAuto.PACKAGE, BLOCKED_OP, !blocked)
        AndroidAutoBlock.DISABLE -> setDisabled(AndroidAuto.PACKAGE, blocked)
        AndroidAutoBlock.REFUSED -> false
    }

    private fun setDisabled(pkg: String, disabled: Boolean): Boolean {
        val out = run("pm", if (disabled) "disable-user" else "default-state", "--user", "current", pkg).trim()
        val set = "new state" in out
        if (set) Log.i(TAG, out) else Log.e(TAG, "Couldn't ${if (disabled) "disable" else "enable"} $pkg: $out")
        return set
    }

    override fun setAppOp(pkg: String, op: String, allowed: Boolean): Boolean {
        val mode = if (allowed) "allow" else "ignore"
        // Runtime permissions' ops are checked by uid.
        val out = run("appops", "set", "--user", "current", "--uid", pkg, op, mode).trim()
        // Op missing on this build; nothing to set.
        if ("Unknown operation string" in out) {
            Log.i(TAG, "No $op on this build")
            return true
        }
        if (out.isNotEmpty()) {
            Log.e(TAG, "Couldn't set $pkg's $op to $mode: $out")
            return false
        }
        Log.i(TAG, "Set $pkg's $op to $mode")
        return true
    }

    /** From "Night mode: yes". */
    override fun nightMode(): String? =
        run("cmd", "uimode", "night").substringAfter("Night mode: ", "").trim().takeIf { it in NIGHT_MODES }

    override fun setNightMode(mode: String): Boolean {
        if (mode !in NIGHT_MODES) return false
        val out = run("cmd", "uimode", "night", mode).trim()
        val set = nightMode() == mode
        if (set) Log.i(TAG, "Set the phone's night mode to $mode") else Log.e(TAG, "Couldn't set night mode to $mode: $out")
        return set
    }

    override fun forceStop(pkg: String) {
        val out = run("am", "force-stop", pkg).trim()
        if (out.isNotEmpty()) Log.e(TAG, "Couldn't force-stop $pkg: $out") else Log.i(TAG, "Force-stopped $pkg")
    }

    override fun inputBlocked(): Boolean = injectionBlocked()

    override fun listening(port: Int): Boolean {
        val local = ":%04X".format(port)
        return listOf("/proc/net/tcp", "/proc/net/tcp6").any { path ->
            try {
                File(path).useLines { lines ->
                    lines.drop(1).any { line ->
                        val fields = line.trim().split(Regex("\\s+"))
                        fields.size > 3 && fields[1].endsWith(local) && fields[3] == "0A"
                    }
                }
            } catch (e: IOException) {
                false
            }
        }
    }

    override fun globalSetting(name: String): String =
        run("settings", "get", "global", name).trim()

    override fun bluetoothAddress(): String =
        run("settings", "get", "secure", "bluetooth_address").trim()

    override fun adapterAddress(): String? = try {
        shellAdapter()?.address
    } catch (e: RuntimeException) {
        Log.w(TAG, "Couldn't read the adapter's address", e)
        null
    }

    override fun grant(pkg: String, permissions: Array<String>) {
        for (permission in permissions) {
            val refusal = run("pm", "grant", pkg, permission).trim()
            if (refusal.isNotEmpty()) Log.w(TAG, "Couldn't grant $permission: $refusal")
        }
    }

    override fun wifiMac(ssid: String?): String? = try {
        Hidden.service<IWifiManager>("wifi", "android.net.wifi.IWifiManager").getConnectionInfo(SHELL, null)
            ?.takeIf { ssid == null || it.ssid == "\"$ssid\"" }
            ?.macAddress
    } catch (e: RuntimeException) {
        Log.w(TAG, "Couldn't read the WiFi's address", e)
        null
    }

    /** Parsed from dumpsys wifi, since sysfs is closed to the shell. */
    override fun interfaceMac(iface: String): String? {
        val prefix = "mLinkProperties {InterfaceName: "
        var inInterface: String? = null
        for (raw in run("dumpsys", "wifi").lineSequence()) {
            val line = raw.trim()
            if (line.startsWith(prefix)) {
                inInterface = line.removePrefix(prefix).substringBefore(' ')
            } else if (line.startsWith("mWifiInfo ") && iface == inInterface) {
                val mac = MAC.find(line)?.groupValues?.get(1)
                if (mac != null && mac != "02:00:00:00:00:00") return mac
            }
        }
        return null
    }

    override fun enableBluetooth() {
        run("cmd", "bluetooth_manager", "enable")
        run("cmd", "bluetooth_manager", "wait-for-state:STATE_ON")
    }

    /**
     * Joins the device's AP as the primary network, with network switching locked and autojoin
     * off so Android never joins it itself.
     */
    override fun joinPrimary(ssid: String, passphrase: String?): Boolean {
        // Apps targeting Q+ can't enable WiFi.
        if ("Wifi is disabled" in run("cmd", "wifi", "status")) {
            Log.i(TAG, "Turning WiFi on")
            run("cmd", "wifi", "set-wifi-enabled", "enabled")
            val on = SystemClock.uptimeMillis() + WIFI_ON_MS
            while ("Wifi is disabled" in run("cmd", "wifi", "status") && SystemClock.uptimeMillis() < on) {
                SystemClock.sleep(WIFI_ON_POLL_MS)
            }
        }
        run("cmd", "wifi", "set-network-selection-config", "enabled", "enabled", "-a", "2")
        // Rides out a crowded channel: a missed ARP reply or a weak spell doesn't drop the AP.
        run("cmd", "wifi", "set-ipreach-disconnect", "disabled")
        val asked = if (passphrase.isNullOrEmpty()) {
            run("cmd", "wifi", "connect-network", ssid, "open", "-d")
        } else {
            run("cmd", "wifi", "connect-network", ssid, "wpa2", passphrase, "-d")
        }
        if (PrimaryJoin.refused(asked)) {
            // Reports drop lines naming the command, as they may hold the password.
            Log.w(TAG, "Android won't let the shell switch WiFi to $ssid")
            leavePrimary(null)
            return false
        }
        if ("Connection failed" in asked) Log.w(TAG, "Android couldn't start connecting to $ssid")
        return true
    }

    override fun onPrimary(ssid: String): Boolean {
        val on = PrimaryJoin.on(ssid, run("cmd", "wifi", "status"))
        if (on) run("cmd", "wifi", "set-connected-score", CONNECTED_SCORE.toString())
        return on
    }

    override fun leavePrimary(ssid: String?) {
        if (ssid != null) {
            // list-networks rows: "<id> <ssid> <security>".
            for (line in run("cmd", "wifi", "list-networks").lineSequence()) {
                val cols = line.trim().split(Regex("\\s+"))
                if (cols.size >= 3 && cols[0].all { it.isDigit() } && " $ssid " in line) {
                    run("cmd", "wifi", "forget-network", cols[0])
                }
            }
        }
        run("cmd", "wifi", "set-network-selection-config", "enabled", "enabled", "-a", "0")
        run("cmd", "wifi", "set-ipreach-disconnect", "enabled")
        run("cmd", "wifi", "reset-connected-score")
    }

    // Hidden, need READ_WALLPAPER_INTERNAL. For cropping the original wallpaper to the device's shape.

    override fun wallpaperOriginal(): ParcelFileDescriptor? = try {
        wallpapers().getWallpaperFile(WallpaperManager.FLAG_SYSTEM, false)
    } catch (e: RuntimeException) {
        Log.w(TAG, "No original wallpaper", e)
        null
    }

    override fun wallpaperCrop(width: Int, height: Int): IntArray? = try {
        wallpapers().getBitmapCrops(listOf(Point(width, height)), WallpaperManager.FLAG_SYSTEM, true)
            ?.firstOrNull()?.let { intArrayOf(it.left, it.top, it.right, it.bottom) }
    } catch (e: RuntimeException) {
        Log.w(TAG, "No wallpaper crop for ${width}x$height", e)
        null
    }

    private fun wallpapers() = Hidden.wrap<HiddenWallpaperManager>(WallpaperManager.getInstance(shellContext()))

    @Synchronized
    override fun release() {
        bars = null
        left = null
        launched.clear()
        looks.clear()
        awake?.stop()
        awake = null
        display?.release()
        display = null
        downAt.clear()
        repeats.values.forEach { it.cancel(false) }
        repeats.clear()
        try {
            closeDevice?.invoke()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't close the VirtualDevice", e)
        }
        closeDevice = null
    }

    override fun destroy() {
        release()
        synchronized(blockLock) { blockHold?.let(::letGo) }
        systemLog?.destroy()
        System.exit(0)
    }
}
