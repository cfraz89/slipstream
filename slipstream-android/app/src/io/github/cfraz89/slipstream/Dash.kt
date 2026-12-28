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
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.LauncherPreview
import io.github.cfraz89.slipstream.launcher.DashApp
import io.github.cfraz89.slipstream.launcher.DashButton
import io.github.cfraz89.slipstream.launcher.DashKey
import io.github.cfraz89.slipstream.launcher.DashMode
import io.github.cfraz89.slipstream.launcher.DashNavigation
import io.github.cfraz89.slipstream.launcher.DashPad
import io.github.cfraz89.slipstream.launcher.DashState
import io.github.cfraz89.slipstream.launcher.Section
import io.github.cfraz89.slipstream.launcher.ShortcutStore
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Feeds [HomeDash] what's on the device's display, and the keys meant for it. */
object Dash {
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
    val isOpen get() = HomeDash.isOpen

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var poller: ScheduledExecutorService? = null
    /** Keys the dash took, whose releases are its too. */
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
        HomeDash.launch = { thread(name = "slipstream-switch") { DeviceDisplay.switchTo(context, it) } }
        val app = context.applicationContext
        HomeDash.changeMode = { Modes.choose(app, front, it) }
        HomeDash.snapshot = { Shell.snapshot(Taskbar.appOf(it)) }
        readControls(context)
        val now = look()
        update(context, Seen(), now)
        // An app left on the display carries on, but one started again may come up blank.
        val carriesOn = now.covered && !Shell.appEnded()
        HomeDash.state = if (carriesOn) DashState.Closed(SystemClock.uptimeMillis()) else DashState.Open()
        val polls = Executors.newSingleThreadScheduledExecutor { Thread(it, "slipstream-dash") }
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

    /** The device's buttons in [mode], as the dash shows them; null with none. */
    fun pad(context: Context, controls: Controls, mode: Mapping): DashPad? {
        val address = Mappings.activeAddress(context)
        if (address != null && Mappings.switchgear(context, address) is DeviceSwitchgear.None) return null
        val dash = controls.dash(mode)
        val modes = controls.modes.map { m ->
            val beside = controls.layout.beside.map { DashButton(it.title, it.mark,controls.label(m, it)) }
            DashMode(m.id, m.name, controls.labels(m), beside, controls.moves(m), controls.opener(m))
        }
        return DashPad(
            controls.type.illustration, modes, controls.modes.indexOfFirst { it.id == mode.id },
            Action.entries.reversed().mapNotNull { action ->
                key(action)?.let { key -> controls.press(dash, action)?.let { key to it } }
            }.toMap(),
        )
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
        HomeDash.apps = apps
        HomeDash.previous = entries.firstOrNull { Taskbar.appOf(it) == previous }
        HomeDash.covered = now.covered
        synchronized(HomeDash) {
            val same = before.covered && before.front == front
            HomeDash.state = DashNavigation.settle(HomeDash.state, same, now.covered, SystemClock.uptimeMillis())
        }
        if (front != before.front) Modes.entered(context, front)
        favourites = pinned
    }

    private fun app(context: Context, entry: String, current: Boolean) =
        DashApp(entry, Taskbar.label(context, entry), Taskbar.icon(context, entry), current)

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
        if (!HomeDash.hosted) DeviceDisplay.launchHome()
        HomeDash.open()
    }

    /** From a touch; it can't close with no app behind it. */
    fun toggle(context: Context) = if (isOpen && seen.covered) HomeDash.close() else open(context)

    /** The navbar's: out of the dash, else the app's. */
    fun back(context: Context) = if (isOpen) HomeDash.press(DashKey.OUT) else DeviceDisplay.key(context, Navbar.KEYCODE_BACK)

    /** Whether the dash took [action]: everything it can use while open, and what opens it. */
    @Synchronized
    fun claims(context: Context, action: Action, down: Boolean): Boolean {
        if (!down) {
            stopRepeating()
            return held.remove(action)
        }
        if (!isOpen && action != Action.DASH) return false
        val key = key(action) ?: return false
        held += action
        if (!isOpen) {
            open(context)
            return true
        }
        HomeDash.press(key)
        // Media skips a track a press.
        if ((key == DashKey.UP || key == DashKey.DOWN) && HomeDash.place?.section != Section.MEDIA) startRepeating(key)
        return true
    }

    private fun key(action: Action) = when (action) {
        Action.UP, Action.PREVIOUS -> DashKey.UP
        Action.DOWN, Action.NEXT -> DashKey.DOWN
        Action.LEFT -> DashKey.PREVIOUS_MENU
        Action.RIGHT, Action.DASH -> DashKey.NEXT_MENU
        Action.SELECT -> DashKey.IN
        Action.BACK -> DashKey.OUT
        else -> null
    }

    private fun startRepeating(key: DashKey) {
        stopRepeating()
        repeat = object : Runnable {
            private var repeats = 0

            override fun run() {
                HomeDash.press(key)
                main.postDelayed(this, if (++repeats < SLOW_REPEATS) REPEAT_MS else FAST_REPEAT_MS)
            }
        }.also { main.postDelayed(it, REPEAT_AFTER_MS) }
    }

    private fun stopRepeating() {
        repeat?.let(main::removeCallbacks)
        repeat = null
    }
}
