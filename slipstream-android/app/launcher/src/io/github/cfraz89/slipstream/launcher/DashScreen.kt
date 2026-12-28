package io.github.cfraz89.slipstream.launcher

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.cfraz89.slipstream.shared

/**
 * The dash as it is on one screen: where it's at, and acting on its keys and touches from any thread. What it lists is
 * [HomeDash]'s. [keyed]: the device's buttons work it, so it shows what's highlighted and what they do.
 */
sealed class DashScreen(start: DashState, val keyed: Boolean) {
    private val main = Handler(Looper.getMainLooper())

    var state by shared { mutableStateOf(start) }
    val isOpen get() = state is DashState.Open
    val place get() = (state as? DashState.Open)?.place

    /** Something is behind it, so it can close. */
    abstract val covered: Boolean

    /** While it's up to be shown. */
    internal var nowPlaying by shared { mutableStateOf<NowPlaying?>(null) }

    /** A control the device's buttons worked; a new object each press, for the player to show it. */
    internal class Worked(val control: String)

    internal var worked by shared { mutableStateOf<Worked?>(null) }
        private set

    /** The [NotificationGroup.id] showing all it has. */
    private var expanded by shared { mutableStateOf<String?>(null) }

    val sections get() = Section.entries.filter { it != Section.BUTTONS || HomeDash.pad != null }

    @Synchronized
    fun open() {
        if (!isOpen) show(DashState.Open())
    }

    @Synchronized
    fun close() {
        if (isOpen) state = DashState.Closed(SystemClock.uptimeMillis())
    }

    /** Each menu starts afresh. */
    private fun show(next: DashState) {
        if (next is DashState.Open && next.place !is Place.OnItem) expanded = null
        state = next
    }

    @Synchronized
    fun press(key: DashKey) {
        val open = state as? DashState.Open ?: return
        val out = DashNavigation.press(open, key, keys(), covered, SystemClock.uptimeMillis())
        show(out.state)
        val (section, name) = out.choice ?: return
        if (section == Section.MEDIA) worked = Worked(name)
        items(section).firstOrNull { it.key.name == name }?.let { main.post(it.run) }
    }

    internal fun touch(section: Section) = show(DashState.Open(Place.Start(section)))

    internal fun touch(section: Section, item: DashItem) {
        val all = items(section).map { it.key }
        when {
            item.key.closes -> close()
            section != Section.MEDIA -> state = DashState.Open(DashNavigation.after(section, all, all.indexOf(item.key).coerceAtLeast(0)))
        }
        item.run()
    }

    internal fun keys() = DashKeys(
        sections.associateWith { section -> items(section).map { it.key } },
        listOfNotNull(
            HomeDash.previous?.let { Section.SHORTCUTS to it }, HomeDash.pad?.let { Section.BUTTONS to it.current.id },
        ).toMap(),
    )

    internal fun items(section: Section): List<DashItem> = when (section) {
        Section.SHORTCUTS -> HomeDash.apps.map { app ->
            DashItem(ItemKey(app.entry), ItemLook.App(app.label, app.icon, app.current)) {
                if (app.current) HomeDash.close() else HomeDash.launch(app.entry)
            }
        }
        Section.ALL_APPS -> HomeDash.allApps.getOrNull().orEmpty().map { app ->
            val entry = app.component.flattenToString()
            DashItem(ItemKey(entry), ItemLook.App(app.label, app.icon, current = false)) { HomeDash.launch(entry) }
        }
        Section.NOTIFICATIONS -> notifications()
        Section.MEDIA -> media()
        Section.BUTTONS -> modes()
    }

    private fun media(): List<DashItem> {
        val player = nowPlaying ?: return emptyList()
        fun control(name: String, run: () -> Unit) = DashItem(ItemKey(name, closes = false), ItemLook.Media(name), run)
        val toggle = control(MediaKeys.TOGGLE, player::toggle)
        return if (player.track.getOrNull() == null) listOf(toggle) else listOf(
            control(MediaKeys.PREVIOUS, player::previous), toggle, control(MediaKeys.NEXT, player::next),
        )
    }

    private fun modes(): List<DashItem> {
        val pad = HomeDash.pad ?: return emptyList()
        return pad.modes.map { mode ->
            DashItem(ItemKey(mode.id, closes = covered), ItemLook.Mode(mode, mode == pad.current)) { HomeDash.changeMode(mode.id) }
        }
    }

    private fun notifications(): List<DashItem> {
        val groups = Notifications.groups
        if (groups.isEmpty()) return emptyList()
        return groups.flatMap(::items) + DashItem(
            ItemKey(":clear", closes = false, then = groups.first().id), ItemLook.ClearAll,
        ) { groups.forEach(Notifications::dismiss) }
    }

    /** One that says a single thing opens; others expand first. */
    private fun items(group: NotificationGroup): List<DashItem> {
        val open = {
            HomeDash.close()
            HomeDash.openNotification(group.latest)
        }
        if (group.lines.size < 2) return listOf(DashItem(ItemKey(group.id), ItemLook.Group(group, expanded = false), open))
        val shown = expanded == group.id
        val header = DashItem(ItemKey(group.id, closes = false), ItemLook.Group(group, shown)) { expanded = group.id.takeIf { !shown } }
        if (!shown) return listOf(header)
        val away = if (group.readable) R.string.mark_read else R.string.dismiss
        return listOf(
            header,
            DashItem(ItemKey("open:${group.id}"), ItemLook.GroupAction(R.string.open_app, group.latest.app, last = false), open),
            DashItem(
                ItemKey("away:${group.id}", closes = false, then = group.id), ItemLook.GroupAction(away, group.latest.app, last = true),
            ) { if (group.readable) Notifications.markRead(group) else Notifications.dismiss(group) },
        )
    }
}

/** On the phone remote, by touch. What's chosen there opens on the device. */
object PhoneDash : DashScreen(DashState.Closed(0), keyed = false) {
    override val covered get() = true
}

internal val LocalDash = staticCompositionLocalOf<DashScreen> { HomeDash }
