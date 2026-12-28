package io.github.cfraz89.slipstream.launcher

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.Loadable
import io.github.cfraz89.slipstream.shared

/** An app as the taskbar names it: a component or a package. */
data class OverlayApp(val entry: String, val label: String, val icon: Drawable?, val current: Boolean = false)

/** What an item is, for drawing it. */
sealed interface ItemLook {
    /** [current]: the app behind the overlay. */
    data class App(val title: String, val icon: Drawable?, val current: Boolean) : ItemLook

    /** [expanded] shows all its lines, and is followed by its [GroupAction]s. */
    data class Group(val group: NotificationGroup, val expanded: Boolean) : ItemLook
    data class GroupAction(val title: Int, val app: String, val last: Boolean) : ItemLook
    data object ClearAll : ItemLook
    data class Media(val control: String) : ItemLook
    data class Mode(val mode: OverlayMode, val current: Boolean) : ItemLook
}

data class OverlayItem(val key: ItemKey, val look: ItemLook, val run: () -> Unit)

/** The overlay over whatever's on the device: what it shows, and acting on its keys and touches from any thread. */
object HomeOverlay {
    private val main = Handler(Looper.getMainLooper())

    var state by shared { mutableStateOf<OverlayState>(OverlayState.Open()) }
    val isOpen get() = state is OverlayState.Open
    val place get() = (state as? OverlayState.Open)?.place

    /** Home, while it's up to draw it. */
    @Volatile internal var host: Any? = null
    val hosted get() = host != null

    /** Supplied by the app: [covered] with an app behind; the apps to list; the [OverlayApp.entry] they start on. */
    var covered by shared { mutableStateOf(false) }
    var apps by shared { mutableStateOf(emptyList<OverlayApp>()) }
    var previous by shared { mutableStateOf<String?>(null) }

    /** Supplied by the app: the device's buttons, null with none. */
    var pad by shared { mutableStateOf<OverlayPad?>(null) }

    /** Supplied by the app, to open an [OverlayApp.entry] and to change to an [OverlayMode.id]. */
    @Volatile var launch: (String) -> Unit = {}
    @Volatile var changeMode: (String) -> Unit = {}

    /** Supplied by the app: how an [OverlayApp.entry] last looked, null where there's no telling. Blocks. */
    @Volatile var snapshot: (String) -> Bitmap? = { null }

    /** The mode just changed to, shown for a moment. */
    var mode by shared { mutableStateOf<OverlayMode?>(null) }

    var guideStep by shared { mutableStateOf<GuideStep?>(null) }

    /** Supplied by the app: keeps the step, null once done. */
    @Volatile var saveGuide: (GuideStep?) -> Unit = {}

    /** Supplied by home. */
    internal var nowPlaying by shared { mutableStateOf<NowPlaying?>(null) }
    internal var allApps by shared { mutableStateOf<Loadable<List<AppEntry>>>(Loadable.Loading) }
    internal var openNotification: (Note) -> Unit = {}

    /** A control the device's buttons worked; a new object each press, for the player to show it. */
    internal class Worked(val control: String)

    internal var worked by shared { mutableStateOf<Worked?>(null) }
        private set

    /** The [NotificationGroup.id] showing all it has. */
    private var expanded by shared { mutableStateOf<String?>(null) }

    val sections get() = Section.entries.filter { it != Section.BUTTONS || pad != null }

    @Synchronized
    fun open() {
        if (isOpen) return
        show(OverlayState.Open())
        if (covered) guide(GuideEvent.Reopened)
    }

    @Synchronized
    fun close() {
        if (isOpen) state = OverlayState.Closed(SystemClock.uptimeMillis())
    }

    /** Each menu starts afresh. */
    private fun show(next: OverlayState) {
        if ((next as? OverlayState.Open)?.place is Place.Start) expanded = null
        state = next
    }

    @Synchronized
    fun press(key: OverlayKey) {
        val open = state as? OverlayState.Open ?: return
        val out = OverlayNavigation.press(open, key, keys(), covered, SystemClock.uptimeMillis())
        show(out.state)
        guide(GuideEvent.Pressed(key))
        val (section, name) = out.choice ?: return
        if (section == Section.MEDIA) worked = Worked(name)
        items(section).firstOrNull { it.key.name == name }?.let { main.post(it.run) }
    }

    internal fun touch(section: Section) {
        guide(GuideEvent.Touched)
        show(OverlayState.Open(Place.Start(section)))
    }

    internal fun touch(section: Section, item: OverlayItem) {
        val all = items(section).map { it.key }
        when {
            item.key.closes -> close()
            section != Section.MEDIA -> state = OverlayState.Open(OverlayNavigation.after(section, all, all.indexOf(item.key).coerceAtLeast(0)))
        }
        item.run()
    }

    @Synchronized
    fun guide(event: GuideEvent) {
        val step = guideStep ?: return
        val next = Guide.after(step, event, pad.steps)
        if (next == step) return
        guideStep = next
        saveGuide(next)
    }

    internal fun skipGuide() {
        guideStep = null
        saveGuide(null)
    }

    internal fun keys() = OverlayKeys(
        sections.associateWith { section -> items(section).map { it.key } },
        listOfNotNull(previous?.let { Section.SHORTCUTS to it }, pad?.let { Section.BUTTONS to it.other.id }).toMap(),
    )

    internal fun items(section: Section): List<OverlayItem> = when (section) {
        Section.SHORTCUTS -> apps.map { app ->
            OverlayItem(ItemKey(app.entry), ItemLook.App(app.label, app.icon, app.current)) { if (!app.current) launch(app.entry) }
        }
        Section.ALL_APPS -> allApps.getOrNull().orEmpty().map { app ->
            val entry = app.component.flattenToString()
            OverlayItem(ItemKey(entry), ItemLook.App(app.label, app.icon, current = false)) { launch(entry) }
        }
        Section.NOTIFICATIONS -> notifications()
        Section.MEDIA -> media()
        Section.BUTTONS -> modes()
    }

    private fun media(): List<OverlayItem> {
        val player = nowPlaying ?: return emptyList()
        fun control(name: String, run: () -> Unit) = OverlayItem(ItemKey(name, closes = false), ItemLook.Media(name), run)
        val toggle = control(MediaKeys.TOGGLE, player::toggle)
        return if (player.track.getOrNull() == null) listOf(toggle) else listOf(
            control(MediaKeys.PREVIOUS, player::previous), toggle, control(MediaKeys.NEXT, player::next),
        )
    }

    private fun modes(): List<OverlayItem> {
        val pad = pad ?: return emptyList()
        return pad.modes.map { mode ->
            OverlayItem(ItemKey(mode.id, closes = covered), ItemLook.Mode(mode, mode == pad.current)) { changeMode(mode.id) }
        }
    }

    private fun notifications(): List<OverlayItem> {
        val groups = Notifications.groups
        if (groups.isEmpty()) return emptyList()
        return groups.flatMap(::items) + OverlayItem(
            ItemKey(":clear", closes = false, then = groups.first().id), ItemLook.ClearAll,
        ) { groups.forEach(Notifications::dismiss) }
    }

    /** One that says a single thing opens; others expand first. */
    private fun items(group: NotificationGroup): List<OverlayItem> {
        val open = { openNotification(group.latest) }
        if (group.lines.size < 2) return listOf(OverlayItem(ItemKey(group.id), ItemLook.Group(group, expanded = false), open))
        val shown = expanded == group.id
        val header = OverlayItem(ItemKey(group.id, closes = false), ItemLook.Group(group, shown)) { expanded = group.id.takeIf { !shown } }
        if (!shown) return listOf(header)
        val away = if (group.readable) R.string.mark_read else R.string.dismiss
        return listOf(
            header,
            OverlayItem(ItemKey("open:${group.id}"), ItemLook.GroupAction(R.string.open_app, group.latest.app, last = false), open),
            OverlayItem(
                ItemKey("away:${group.id}", closes = false, then = group.id), ItemLook.GroupAction(away, group.latest.app, last = true),
            ) { if (group.readable) Notifications.markRead(group) else Notifications.dismiss(group) },
        )
    }
}
