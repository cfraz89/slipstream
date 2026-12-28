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
import io.github.cfraz89.slipstream.launcher.HomeOverlay
import io.github.cfraz89.slipstream.launcher.LauncherPreview
import io.github.cfraz89.slipstream.launcher.OverlayApp
import io.github.cfraz89.slipstream.launcher.OverlayKey
import io.github.cfraz89.slipstream.launcher.OverlayMode
import io.github.cfraz89.slipstream.launcher.OverlayNavigation
import io.github.cfraz89.slipstream.launcher.OverlayPad
import io.github.cfraz89.slipstream.launcher.OverlayState
import io.github.cfraz89.slipstream.launcher.steps
import io.github.cfraz89.slipstream.launcher.Section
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
    /** After [SLOW_REPEATS], for a long list. */
    private const val FAST_REPEAT_MS = 45L
    private const val SLOW_REPEATS = 8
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
        val app = context.applicationContext
        HomeOverlay.changeMode = { Modes.choose(app, front, it) }
        HomeOverlay.snapshot = { Shell.snapshot(Taskbar.appOf(it)) }
        readControls(context)
        val step = Profiles.global(app).getString(PREF_GUIDE, null)
        HomeOverlay.guideStep = HomeOverlay.pad.steps.let { steps ->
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

    /** The device's buttons; again when settings change them. */
    fun readControls(context: Context) {
        Modes.reset()
        Modes.entered(context, front)
    }

    /** The device's buttons in [mode], as the overlay shows them; null with none. */
    fun pad(context: Context, controls: Controls, mode: Mapping): OverlayPad? {
        val address = Mappings.activeAddress(context)
        if (address != null && Mappings.buttons(context, address) is DeviceButtons.None) return null
        val overlay = controls.overlay(mode)
        val modes = controls.modes.map { m ->
            val beside = controls.layout.buttons.map { "${it.title}: ${controls.label(m, it).text}" }
            OverlayMode(m.id, m.name, controls.labels(m), beside, controls.moves(m), controls.opener(m))
        }
        return OverlayPad(
            controls.layout.shape, modes, controls.modes.indexOfFirst { it.id == mode.id },
            Action.entries.reversed().mapNotNull { action ->
                key(action)?.let { key -> controls.press(overlay, action)?.let { key to it } }
            }.toMap(),
        )
    }

    /** The guide from its start, the next time the overlay's up. */
    fun replayGuide(context: Context) {
        Profiles.global(context).edit().remove(PREF_GUIDE).apply()
        HomeOverlay.guideStep = HomeOverlay.pad.steps.firstOrNull()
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
        entries = Taskbar.arrange(entries, pinned, now.recent, pinned.size + OPEN_APPS)
        // Before [seen], as loading the apps takes a while.
        val apps = entries.map { app(context, it, Taskbar.appOf(it) == front) }
        val previous = AppHistory.previous(history(context), front, entries.map(Taskbar::appOf))
        seen = now
        HomeOverlay.apps = apps
        HomeOverlay.previous = entries.firstOrNull { Taskbar.appOf(it) == previous }
        HomeOverlay.covered = now.covered
        synchronized(HomeOverlay) {
            val same = before.covered && before.front == front
            HomeOverlay.state = OverlayNavigation.settle(HomeOverlay.state, same, now.covered, SystemClock.uptimeMillis())
        }
        if (front != before.front) Modes.entered(context, front)
        favourites = pinned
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
        // Media skips a track a press.
        if ((key == OverlayKey.UP || key == OverlayKey.DOWN) && HomeOverlay.place?.section != Section.MEDIA) startRepeating(key)
        return true
    }

    private fun key(action: Action) = when (action) {
        Action.UP, Action.PREVIOUS -> OverlayKey.UP
        Action.DOWN, Action.NEXT -> OverlayKey.DOWN
        Action.LEFT -> OverlayKey.PREVIOUS_MENU
        Action.RIGHT, Action.OVERLAY -> OverlayKey.NEXT_MENU
        Action.SELECT -> OverlayKey.IN
        Action.BACK -> OverlayKey.OUT
        Action.VOICE, Action.NONE -> null
    }

    private fun startRepeating(key: OverlayKey) {
        stopRepeating()
        repeat = object : Runnable {
            private var repeats = 0

            override fun run() {
                HomeOverlay.press(key)
                main.postDelayed(this, if (++repeats < SLOW_REPEATS) REPEAT_MS else FAST_REPEAT_MS)
            }
        }.also { main.postDelayed(it, REPEAT_AFTER_MS) }
    }

    private fun stopRepeating() {
        repeat?.let(main::removeCallbacks)
        repeat = null
    }
}
