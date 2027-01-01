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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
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
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.ShortcutStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.thread

/** Feeds [HomeDash] what's on the device's display, and the keys meant for it. */
object Dash {
    private const val TAG = "slipstream"
    /** For the server's first word of the display. */
    private const val SEEN_WAIT_MS = 3_000L
    /** As Android repeats a held key, but slower, for a list. */
    private const val REPEAT_AFTER_MS = 400L
    private const val REPEAT_MS = 110L
    /** After [SLOW_REPEATS], for a long list. */
    private const val FAST_REPEAT_MS = 45L
    private const val SLOW_REPEATS = 8
    private const val PREF_HISTORY = "app_history"

    /** [Shell.seen], once the apps in it are loaded. */
    var seen by shared { mutableStateOf(Seen()) }
        private set

    var favourites by shared { mutableStateOf(emptyList<ComponentName>()) }
        private set

    /** Besides [favourites], open or from earlier sessions, latest first. */
    var recents by shared { mutableStateOf(emptyList<String>()) }
        private set

    val front get() = seen.front
    val isOpen get() = HomeDash.isOpen

    private val main = Handler(Looper.getMainLooper())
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
        HomeDash.changeMode = { mode -> front?.let { Modes.choose(app, it, mode) } }
        HomeDash.chosen = { Modes.used(app, front) }
        HomeDash.snapshot = { AppLooks.of(app, Taskbar.appOf(it)) }
        val live = LauncherPreview.profile == null
        val settings = QuickSettings.read(app, Profiles.currentId(context))
        HomeDash.settings = settings
        if (live) {
            QuickSettings.connect(app)
            PhoneTheme.show(app, settings.theme)
        }
        readControls(context)
        val display = snapshotFlow { Shell.seen }.filterNotNull()
        val now = runBlocking { withTimeoutOrNull(SEEN_WAIT_MS) { display.first() } } ?: Seen()
        update(context, Seen(), now)
        // An app left on the display carries on, but one started again may come up blank.
        val carriesOn = now.covered && !Shell.appEnded()
        synchronized(HomeDash) {
            // Home may be up already, and worked.
            val worked = HomeDash.state as? DashState.Open
            HomeDash.state = if (carriesOn) DashState.Closed(SystemClock.uptimeMillis()) else worked ?: DashState.Open()
        }
        val scope = CoroutineScope(Dispatchers.Default.limitedParallelism(1))
        scope.launch { QuickSettings.follow(context).collect { HomeDash.settings = it } }
        scope.launch {
            // Not its items, which may be private.
            snapshotFlow { HomeDash.place?.let { "${it::class.simpleName} ${it.section}" } ?: "closed" }
                .collect { Log.i(TAG, "Dash: $it") }
        }
        // Apart, as it blocks.
        if (live) scope.launch(Dispatchers.IO) {
            QuickSettings.follow(context).map { it.theme }.distinctUntilChanged().collect { PhoneTheme.show(app, it) }
        }
        if (live) scope.launch(Dispatchers.IO) {
            AppLooks.retain(app, (history(app) + ShortcutStore.all(app).map { it.packageName }).toSet())
            var last: String? = null
            // As the dash covers an app, or another replaces it.
            snapshotFlow { front to isOpen }.collect { (front, open) ->
                if (front != last) last?.let { AppLooks.keep(app, it) }
                if (open) front?.let { AppLooks.keep(app, it) }
                last = front
            }
        }
        scope.launch(Dispatchers.IO) {
            var set = AppOverrides.densities(app)
            Shell.setAppDensities(set)
            Profiles.global(app).changes().map { AppOverrides.densities(app) }.collectLatest {
                if (it == set) return@collectLatest
                delay(DeviceScale.LIVE_SETTLE_MS)
                Shell.setAppDensities(it)
                set = it
            }
        }
        scope.launch {
            combine(display, favouritesChanged()) { seen, _ -> seen }.collect {
                try {
                    update(context, seen, it)
                } catch (e: RuntimeException) {
                    Log.w(TAG, "Couldn't show what's on the display", e)
                }
            }
        }
        scope.launch {
            snapshotFlow { HomeDash.state to seen.covered }.collectLatest { (state, covered) ->
                if (state !is DashState.Closed || covered) return@collectLatest
                delay(state.since + DashNavigation.SETTLE_MS - SystemClock.uptimeMillis())
                settle(was = false, covered = false)
            }
        }
        return Runnable {
            scope.cancel()
            // Taken before the display goes.
            if (live) front?.let { left -> Shell.snapshot(left)?.let { thread(name = "slipstream-look") { AppLooks.save(app, left, it) } } }
            // The next display's starts afresh.
            HomeDash.close()
        }
    }

    /** At first and at each change. */
    private fun favouritesChanged() = callbackFlow {
        val changed: () -> Unit = { trySend(Unit) }
        ShortcutStore.listeners += changed
        send(Unit)
        awaitClose { ShortcutStore.listeners -= changed }
    }.conflate()

    /** The device's buttons; again when settings change them. */
    fun readControls(context: Context) = Modes.changed(context, front)

    /** The device's buttons in [mode], as the dash shows them; null with none. */
    fun pad(context: Context, controls: Controls, mode: Mapping): DashPad? {
        val address = Mappings.activeAddress(context)
        if (address != null && Mappings.switchgear(context, address) is DeviceSwitchgear.None) return null
        val modes = controls.listed.map { m ->
            val beside = controls.layout.beside.map { DashButton(it.title, it.mark, controls.label(m, it)) }
            DashMode(m.id, controls.title(m),controls.labels(m), beside, controls.icon(m))
        }
        return DashPad(
            controls.type.illustration, modes, modes.indexOfFirst { it.id == mode.id },
            controls.layered, controls.navigationOrientations, controls.opener, controls.basics(),
        )
    }

    /** At once, so the dash is never seen over an app just opened. */
    private fun settle(was: Boolean, covered: Boolean) = synchronized(HomeDash) {
        Snapshot.withMutableSnapshot {
            HomeDash.underApp = covered
            HomeDash.state = DashNavigation.settle(HomeDash.state, was, covered, SystemClock.uptimeMillis())
        }
    }

    private fun update(context: Context, before: Seen, now: Seen) {
        val front = now.front
        val entered = front != null && front != before.front
        if (entered && LauncherPreview.profile == null) visited(context, front)
        val pinned = ShortcutStore.all(context)
        val pm = context.packageManager
        val installed = history(context).filter { it in now.recent || pm.getLaunchIntentForPackage(it) != null }
        val recents = AppHistory.recents(now.recent, installed, pinned.map { it.packageName }.toSet())
        entries = Taskbar.arrange(entries, pinned, recents, pinned.size + recents.size + 1)
        // Before [seen], as loading the apps takes a while.
        val apps = entries.map { app(context, it, Taskbar.appOf(it) == front) }
        val previous = AppHistory.previous(history(context), front, entries.map(Taskbar::appOf))
        seen = now
        HomeDash.apps = apps
        HomeDash.previous = entries.firstOrNull { Taskbar.appOf(it) == previous }
        HomeDash.immersive = now.immersive
        settle(was = before.covered && before.front == front, now.covered)
        if (front != before.front) Modes.entered(context, front)
        favourites = pinned
        this.recents = recents
    }

    private fun app(context: Context, entry: String, current: Boolean) =
        DashApp(entry, Taskbar.label(context, entry), Taskbar.icon(context, entry), current)

    private fun history(context: Context) = history
        ?: Profiles.global(context).getString(PREF_HISTORY, null).orEmpty().split('\n').filter { it.isNotEmpty() }.also { history = it }

    /** Whether an app has been used in a session. */
    fun hasHistory(context: Context) = history(context).isNotEmpty()

    private fun visited(context: Context, app: String) {
        val now = AppHistory.visited(history(context), app)
        history = now
        Profiles.global(context).edit().putString(PREF_HISTORY, now.joinToString("\n")).apply()
    }

    fun open(context: Context) {
        if (!HomeDash.hosted) DeviceDisplay.launchHome()
        HomeDash.open()
    }

    /** From a touch; it can't close with no app behind it. */
    fun toggle(context: Context) {
        HomeDash.byTouch = true
        if (isOpen && HomeDash.covered) HomeDash.close() else open(context)
    }

    /** The navbar's: the dash's, else the app's. */
    fun back(context: Context) = if (isOpen) HomeDash.back() else DeviceDisplay.key(context, Navbar.KEYCODE_BACK)

    /** Whether the dash took [action]: everything it can use while open, and what opens it. */
    @Synchronized
    fun claims(context: Context, action: Action, down: Boolean): Boolean {
        if (!down) {
            stopRepeating()
            return held.remove(action)
        }
        // On home it shows even while an app it chose is on its way.
        if (!isOpen && HomeDash.covered && action != Action.DASH) return false
        val key = key(action) ?: return false
        held += action
        HomeDash.byTouch = false
        if (!isOpen) {
            open(context)
            return true
        }
        HomeDash.press(key)
        // A press is one menu, or one track in Media.
        if ((key == DashKey.UP || key == DashKey.DOWN) && HomeDash.place is Place.OnItem) startRepeating(key)
        return true
    }

    private fun key(action: Action) = when (action) {
        Action.UP, Action.PREVIOUS -> DashKey.UP
        Action.DOWN, Action.NEXT -> DashKey.DOWN
        Action.LEFT -> DashKey.PREVIOUS_MENU
        Action.RIGHT -> DashKey.NEXT_MENU
        Action.SELECT -> DashKey.IN
        Action.BACK -> DashKey.OUT
        Action.DASH, Action.CLOSE_DASH -> DashKey.CLOSE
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
