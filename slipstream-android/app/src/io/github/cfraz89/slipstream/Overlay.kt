package io.github.cfraz89.slipstream

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.launcher.AppHistory
import io.github.cfraz89.slipstream.launcher.GuidePad
import io.github.cfraz89.slipstream.launcher.HomeOverlay
import io.github.cfraz89.slipstream.launcher.LauncherPreview
import io.github.cfraz89.slipstream.launcher.OverlayApp
import io.github.cfraz89.slipstream.launcher.OverlayKey
import io.github.cfraz89.slipstream.launcher.OverlayNavigation
import io.github.cfraz89.slipstream.launcher.OverlayState
import io.github.cfraz89.slipstream.launcher.ShortcutStore
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Feeds [HomeOverlay] what's on the device's display, and the keys meant for it. */
object Overlay {
    private const val TAG = "slipstream"
    /** Apps open and close without telling us. */
    private const val POLL_MS = 1_000L
    /** For a switch to show. */
    private const val SWITCH_MS = 300L
    /** As Android repeats a held key, but slower, for a list. */
    private const val REPEAT_AFTER_MS = 400L
    private const val REPEAT_MS = 110L
    /** Open apps listed after the favourites. */
    private const val OPEN_APPS = 8
    private const val PREF_HISTORY = "app_history"
    private const val PREF_GUIDE = "overlay_guide"
    private const val GUIDE_DONE = "done"

    /** [top] is the package showing; [recent] the display's apps, top first. */
    data class Seen(
        val top: String? = null,
        val covered: Boolean = false,
        val immersive: Boolean = false,
        val recent: List<String> = emptyList(),
    ) {
        /** The app over the wallpaper. */
        val front get() = recent.firstOrNull().takeIf { covered }
    }

    var seen by shared { mutableStateOf(Seen()) }
        private set

    var favourites by shared { mutableStateOf(emptyList<ComponentName>()) }
        private set

    val front get() = seen.front
    val isOpen get() = HomeOverlay.isOpen

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var poller: ScheduledExecutorService? = null
    /** Keys the overlay took, whose releases are its too. */
    private val held = mutableSetOf<Action>()
    private var repeat: Runnable? = null
    private var history: List<String>? = null
    /** As [Taskbar.arrange] gives them. */
    private var entries = emptyList<String>()

    /** Follows the display, just opened, until the result is run. Blocks. */
    fun watch(context: Context): Runnable {
        // Over apps, with the phone locked too.
        Shell.setAppOp(APP_ID, "SYSTEM_ALERT_WINDOW", true)
        Shell.setAppOp(APP_ID, "SYSTEM_APPLICATION_OVERLAY", true)
        HomeOverlay.launch = { thread(name = "slipstream-switch") { DeviceDisplay.switchTo(context, it) } }
        HomeOverlay.assistant = { thread(name = "slipstream-assistant") { DeviceDisplay.voice() } }
        readControls(context)
        val app = context.applicationContext
        val step = Profiles.global(app).getString(PREF_GUIDE, null)
        HomeOverlay.guideStep = HomeOverlay.guidePad.steps.let { steps ->
            if (step == GUIDE_DONE) null else steps.firstOrNull { it.name == step } ?: steps.firstOrNull()
        }
        HomeOverlay.saveGuide = { Profiles.global(app).edit().putString(PREF_GUIDE, it?.name ?: GUIDE_DONE).apply() }
        val now = look()
        // An app left on the display carries on.
        HomeOverlay.state = if (now.covered) OverlayState.Closed(SystemClock.uptimeMillis()) else OverlayState.Open()
        update(context, Seen(), now)
        val polls = Executors.newSingleThreadScheduledExecutor { Thread(it, "slipstream-overlay") }
        poller?.shutdownNow()
        poller = polls
        polls.scheduleWithFixedDelay({ poll(context) }, POLL_MS, POLL_MS, TimeUnit.MILLISECONDS)
        return Runnable {
            polls.shutdownNow()
            if (poller === polls) poller = null
        }
    }

    /** The device's buttons, for the guide and the mode pill; again when settings change them. */
    fun readControls(context: Context) {
        val address = Mappings.activeAddress(context)
        val controls = Mappings.active(context)
        val pad = if (address == null) controls.pad else Mappings.pad(context, address)
        HomeOverlay.guidePad = GuidePad(pad?.places?.keys.orEmpty(), controls.switches, controls.opener)
        Modes.reset()
        seen.front?.let { Modes.entered(context, it) }
    }

    /** The guide from its start, the next time the overlay's up. */
    fun replayGuide(context: Context) {
        Profiles.global(context).edit().remove(PREF_GUIDE).apply()
        HomeOverlay.guideStep = HomeOverlay.guidePad.steps.firstOrNull()
    }

    private fun look() = Seen(Shell.topPackage(), Shell.coversHome(), false, Shell.recentApps())
        .let { it.copy(immersive = it.top in Shell.immersiveApps()) }

    private fun poll(context: Context) {
        try {
            update(context, seen, look())
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't read what's on the display", e)
        }
    }

    private fun update(context: Context, before: Seen, now: Seen) {
        val front = now.front
        val entered = front != null && front != before.front
        if (entered && LauncherPreview.profile == null) visited(context, front)
        val pinned = ShortcutStore.all(context)
        val pm = context.packageManager
        // Before [seen], as loading the apps takes a while.
        HomeOverlay.previous = AppHistory.previous(history(context), front, pinned.map { it.packageName }) { pm.getLaunchIntentForPackage(it) != null }
            ?.let { app(context, it, false) }
        seen = now
        HomeOverlay.covered = now.covered
        synchronized(HomeOverlay) {
            val same = before.covered && before.front == front
            HomeOverlay.state = OverlayNavigation.settle(HomeOverlay.state, same, now.covered, SystemClock.uptimeMillis())
        }
        if (entered) Modes.entered(context, front)
        favourites = pinned
        entries = Taskbar.arrange(entries, pinned, now.recent, pinned.size + OPEN_APPS)
        HomeOverlay.apps = entries.map { app(context, it, Taskbar.appOf(it) == front) }
    }

    private fun app(context: Context, entry: String, current: Boolean) =
        OverlayApp(entry, Taskbar.label(context, entry), Taskbar.icon(context, entry), current)

    private fun history(context: Context) = history
        ?: Profiles.global(context).getString(PREF_HISTORY, null).orEmpty().split('\n').filter { it.isNotEmpty() }.also { history = it }

    private fun visited(context: Context, app: String) {
        val now = AppHistory.visited(history(context), app)
        history = now
        Profiles.global(context).edit().putString(PREF_HISTORY, now.joinToString("\n")).apply()
    }

    /** Shows a switch without waiting for the next poll. */
    fun refreshSoon(context: Context) {
        try {
            poller?.schedule({ poll(context) }, SWITCH_MS, TimeUnit.MILLISECONDS)
        } catch (ignored: RejectedExecutionException) {
        }
    }

    fun open(context: Context) {
        if (!HomeOverlay.hosted) DeviceDisplay.launchHome()
        HomeOverlay.open()
    }

    /** From a touch; it can't close with no app behind it. */
    fun toggle(context: Context) = if (isOpen && seen.covered) HomeOverlay.close() else open(context)

    /** The navbar's: out of the overlay, else the app's. */
    fun back(context: Context) = if (isOpen) HomeOverlay.press(OverlayKey.OUT) else DeviceDisplay.key(context, Navbar.KEYCODE_BACK)

    /** Whether the overlay took [action]: everything it can use while open, and what opens it. */
    @Synchronized
    fun claims(context: Context, action: Action, down: Boolean): Boolean {
        if (!down) {
            stopRepeating()
            return held.remove(action)
        }
        if (!isOpen && action != Action.OVERLAY) return false
        val key = key(action) ?: return false
        held += action
        if (!isOpen) {
            open(context)
            return true
        }
        HomeOverlay.press(key)
        if (key == OverlayKey.UP || key == OverlayKey.DOWN) startRepeating(key)
        return true
    }

    private fun key(action: Action) = when (action) {
        Action.UP, Action.PREVIOUS -> OverlayKey.UP
        Action.DOWN, Action.NEXT -> OverlayKey.DOWN
        Action.LEFT, Action.BACK -> OverlayKey.OUT
        Action.RIGHT, Action.SELECT -> OverlayKey.IN
        Action.OVERLAY -> OverlayKey.MIDDLE
        Action.MODE, Action.VOICE, Action.NONE -> null
    }

    private fun startRepeating(key: OverlayKey) {
        stopRepeating()
        repeat = object : Runnable {
            override fun run() {
                HomeOverlay.press(key)
                main.postDelayed(this, REPEAT_MS)
            }
        }.also { main.postDelayed(it, REPEAT_AFTER_MS) }
    }

    private fun stopRepeating() {
        repeat?.let(main::removeCallbacks)
        repeat = null
    }
}
