package io.github.cfraz89.slipstream.launcher

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.cfraz89.slipstream.SoundOutput
import io.github.cfraz89.slipstream.shared
import io.github.cfraz89.slipstream.ui.R as UiR

/**
 * The dash as it is on one screen: where it's at, and acting on its keys and touches from any thread. What it lists is
 * [HomeDash]'s. [keyed]: the device's buttons work it, so it shows what's highlighted.
 */
sealed class DashScreen(start: DashState, val keyed: Boolean) {
    private val main = Handler(Looper.getMainLooper())

    var state by shared { mutableStateOf(start) }
    val isOpen get() = state is DashState.Open
    val place get() = (state as? DashState.Open)?.let { it.place ?: start }

    /** Something is behind it, so it can close. */
    abstract val covered: Boolean

    /** As [DashNavigation.start] has it. */
    protected abstract val layered: Boolean

    internal val start get() = DashNavigation.start(layered)

    /** While it's up to be shown. */
    internal var nowPlaying by shared { mutableStateOf<NowPlaying?>(null) }

    /** A control the device's buttons worked; a new object each press, for the player to show it. */
    internal class Worked(val control: String)

    internal var worked by shared { mutableStateOf<Worked?>(null) }
        private set

    /** The [NotificationGroup.id] showing all it has. */
    private var expanded by shared { mutableStateOf<String?>(null) }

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
        val out = DashNavigation.press(place ?: return, key, keys(), covered, SystemClock.uptimeMillis())
        show(out.state)
        val (section, name) = out.choice ?: return
        if (section == Section.MEDIA) worked = Worked(name) else main.post { HomeDash.chosen() }
        items(section).flatMap { it.inside + it }.firstOrNull { it.key.name == name }?.let { main.post(it.run) }
    }

    /** The phone's or the navbar's back: out of a layer, else closed. */
    fun back() = press(if (place is Place.Within) DashKey.OUT else DashKey.CLOSE)

    @Synchronized
    internal fun touch(section: Section) =show(DashState.Open(Place.Start(section)))

    @Synchronized
    internal fun touch(section: Section, item: DashItem) {
        if (item.look is ItemLook.PageTitle) return press(DashKey.OUT)
        val from = place?.takeIf { it.section == section } ?: Place.Start(section)
        show(DashNavigation.choose(from,item.key.name, keys(), SystemClock.uptimeMillis()).state)
        item.run()
    }

    internal fun keys() = DashKeys(
        Section.entries.associateWith { section -> items(section).map { it.key } },
        listOfNotNull(HomeDash.previous?.let { Section.SHORTCUTS to it }).toMap(),
        // With only up and down to move by, they go through every item.
        if (layered) emptyMap() else Section.entries.filter { HomeDash.view(it) == AppsView.GRID }.associateWith { GRID_COLUMNS },
    )

    /** What shows at [place]: its section's items, or the page of the one it's in. */
    internal fun shown(place: Place): List<DashItem> {
        val items = items(place.section)
        val within = items.firstOrNull { it.key.name == (place as? Place.Within)?.item }
        val setting = (within?.look as? ItemLook.Setting)?.setting ?: return items
        val page = if (within.key.inside is Inside.Steps) listOf(within.copy(look = ItemLook.Scale, heading = null)) else within.inside
        return listOf(DashItem(ItemKey(":title"), ItemLook.PageTitle(setting))) + page
    }

    private fun items(section: Section): List<DashItem> = when (section) {
        Section.SHORTCUTS -> HomeDash.apps.map { app ->
            DashItem(ItemKey(app.entry), ItemLook.App(app.label, app.icon, app.current)) {
                // Choosing it has closed this dash, but not the device's from the phone's.
                if (!app.current) HomeDash.launch(app.entry) else if (this != HomeDash) HomeDash.close()
            }
        }
        Section.ALL_APPS -> HomeDash.allApps.getOrNull().orEmpty().map { app ->
            val entry = app.component.flattenToString()
            DashItem(ItemKey(entry), ItemLook.App(app.label, app.icon, current = false)) { HomeDash.launch(entry) }
        }
        Section.NOTIFICATIONS -> notifications()
        Section.MEDIA -> media()
        Section.SETTINGS -> settings()
    }

    private fun media(): List<DashItem> {
        val player = nowPlaying ?: return emptyList()
        fun control(name: String, run: () -> Unit) = DashItem(ItemKey(name, closes = false), ItemLook.Media(name), run = run)
        val toggle = control(MediaKeys.TOGGLE, player::toggle)
        return if (player.track.getOrNull() == null) listOf(toggle) else listOf(
            control(MediaKeys.PREVIOUS, player::previous), toggle, control(MediaKeys.NEXT, player::next),
        )
    }

    private fun settings(): List<DashItem> {
        fun choices(setting: QuickSetting, starts: String, inside: List<DashItem>) = DashItem(
            ItemKey(setting.name, inside = Inside.Choices(inside.map { it.key }, starts)), ItemLook.Setting(setting), inside,
        )
        val mapping = HomeDash.pad?.let { pad ->
            choices(QuickSetting.MAPPING, pad.current.id, pad.modes.map { mode ->
                DashItem(ItemKey(mode.id, closes = covered), ItemLook.Mode(mode, mode == pad.current)) { HomeDash.changeMode(mode.id) }
            })
        }
        val settings = HomeDash.settings
        val theme = settings?.let { (current) ->
            choices(QuickSetting.THEME, current.name, Theme.entries.map {
                DashItem(ItemKey(it.name, closes = false), ItemLook.ThemeChoice(it, it == current)) { HomeDash.changeTheme(it) }
            })
        }
        val views = QuickSetting.entries.mapNotNull { setting ->
            val section = setting.views ?: return@mapNotNull null
            val current = settings?.views?.get(section) ?: return@mapNotNull null
            fun name(view: AppsView) = "${setting.name}:${view.name}"
            choices(setting, name(current), AppsView.entries.map {
                DashItem(ItemKey(name(it), closes = false), ItemLook.ViewChoice(it, it == current)) { HomeDash.changeView(section, it) }
            })
        }
        val sound = settings?.sound?.let { sound ->
            fun name(output: SoundOutput) = "sound:${output.name}"
            choices(QuickSetting.SOUND, name(sound.output), SoundOutput.entries.map {
                DashItem(ItemKey(name(it), closes = false), ItemLook.SoundChoice(sound.title(it), sound.icon(it), it == sound.output)) { HomeDash.changeSound(it) }
            })
        }
        val scale = settings?.let {
            fun step(larger: Boolean) = DashItem(ItemKey(if (larger) ":larger" else ":smaller", closes = false), ItemLook.Step(larger)) {
                HomeDash.changeScale { it.stepped(if (larger) 1 else -1) }
            }
            val (larger, smaller) = step(true) to step(false)
            DashItem(
                ItemKey(QuickSetting.SCALE.name, inside = Inside.Steps(larger.key, smaller.key)),
                ItemLook.Setting(QuickSetting.SCALE), listOf(larger, smaller),
            )
        }
        val confirm = DashItem(ItemKey(":confirm"), ItemLook.Choice(R.string.confirm, UiR.drawable.ic_sl_power, destructive = true)) {
            HomeDash.disconnect()
        }
        val cancel = DashItem(ItemKey(":cancel", closes = false), ItemLook.Choice(R.string.cancel, UiR.drawable.ic_sl_close, destructive = false))
        fun List<DashItem>.under(title: Int, of: String?) =
            mapIndexed { i, item -> if (i == 0) item.copy(heading = Heading(title, of)) else item }
        return listOfNotNull(mapping, scale, sound).under(R.string.device, settings?.device) +
            (listOfNotNull(theme) + views).under(R.string.profile, settings?.profile) +
            choices(QuickSetting.DISCONNECT, confirm.key.name, listOf(confirm, cancel))
    }

    private fun notifications(): List<DashItem> {
        val groups = Notifications.groups
        if (groups.isEmpty()) return emptyList()
        return groups.flatMap(::items) + DashItem(
            ItemKey(":clear", closes = false, then = groups.first().id), ItemLook.ClearAll,
        ) { Notifications.dismiss(groups) }
    }

    /** One that says a single thing opens; others expand first. */
    private fun items(group: NotificationGroup): List<DashItem> {
        val open = {
            HomeDash.close()
            HomeDash.openNotification(group.latest)
        }
        if (group.lines.size < 2) return listOf(DashItem(ItemKey(group.id), ItemLook.Group(group, expanded = false), run = open))
        val shown = expanded == group.id
        val header = DashItem(ItemKey(group.id, closes = false), ItemLook.Group(group, shown)) { expanded = group.id.takeIf { !shown } }
        if (!shown) return listOf(header)
        val away = if (group.readable) R.string.mark_read else R.string.dismiss
        return listOf(
            header,
            DashItem(ItemKey("open:${group.id}"), ItemLook.GroupAction(R.string.open_app, group.latest.app, last = false), run = open),
            DashItem(
                ItemKey("away:${group.id}", closes = false, then = group.id), ItemLook.GroupAction(away, group.latest.app, last = true),
            ) { if (group.readable) Notifications.markRead(group) else Notifications.dismiss(listOf(group)) },
        )
    }
}

/** On the phone remote, by touch. What's chosen there opens on the device. */
object PhoneDash : DashScreen(DashState.Closed(0), keyed = false) {
    override val covered get() = true
    override val layered get() = false
}

internal val LocalDash = staticCompositionLocalOf<DashScreen> { HomeDash }
