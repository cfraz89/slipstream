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
        items(section).flatMap { it.inside + it }.firstOrNull { it.key.name == name }?.let { main.post(it.run) }
    }

    /** The phone's or the navbar's back: out of a layer, else closed. */
    fun back() = press(if (place is Place.Within) DashKey.OUT else DashKey.CLOSE)

    internal fun touch(section: Section) = show(DashState.Open(Place.Start(section)))

    @Synchronized
    internal fun touch(section: Section, item: DashItem) {
        val open = (state as? DashState.Open)?.takeIf { it.place.section == section } ?: DashState.Open(Place.Start(section))
        val within = (open.place as? Place.Within)?.item
        if (item.look is ItemLook.PageTitle || within == item.key.name) return press(DashKey.OUT)
        show(DashNavigation.choose(open, item.key.name, keys(), SystemClock.uptimeMillis()).state)
        item.run()
    }

    internal fun keys() = DashKeys(
        Section.entries.associateWith { section -> items(section).map { it.key } },
        listOfNotNull(HomeDash.previous?.let { Section.SHORTCUTS to it }).toMap(),
    )

    /** What shows at [place]: its section's items with those of the layer it's in, or a page of only those. */
    internal fun shown(place: Place): List<DashItem> {
        val within = (place as? Place.Within)?.item
        return items(place.section, within).flatMap { item ->
            val setting = (item.look as? ItemLook.Setting)?.setting
            when {
                item.key.name != within || item.look is ItemLook.Scale -> listOf(item)
                setting?.page == true -> return listOf(DashItem(ItemKey(":title"), ItemLook.PageTitle(setting))) + item.inside
                else -> listOf(item) + item.inside
            }
        }
    }

    /** [within]: the item whose layer is open. */
    private fun items(section: Section, within: String? = null): List<DashItem> = when (section) {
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
        Section.SETTINGS -> settings(within)
    }

    private fun media(): List<DashItem> {
        val player = nowPlaying ?: return emptyList()
        fun control(name: String, run: () -> Unit) = DashItem(ItemKey(name, closes = false), ItemLook.Media(name), run = run)
        val toggle = control(MediaKeys.TOGGLE, player::toggle)
        return if (player.track.getOrNull() == null) listOf(toggle) else listOf(
            control(MediaKeys.PREVIOUS, player::previous), toggle, control(MediaKeys.NEXT, player::next),
        )
    }

    private fun settings(within: String?): List<DashItem> {
        fun choices(setting: QuickSetting, starts: String, inside: List<DashItem>) = DashItem(
            ItemKey(setting.name, inside = Inside.Choices(inside.map { it.key }, starts)),
            ItemLook.Setting(setting, within == setting.name), inside,
        )
        val mapping = HomeDash.pad?.let { pad ->
            choices(QuickSetting.MAPPING, pad.current.id, pad.modes.map { mode ->
                DashItem(ItemKey(mode.id, closes = covered), ItemLook.Mode(mode, mode == pad.current)) { HomeDash.changeMode(mode.id) }
            })
        }
        val display = HomeDash.settings?.let { (theme, scale) ->
            val themes = Theme.entries.map {
                DashItem(ItemKey(it.name, closes = false), ItemLook.Choice(it.title, it == theme, it == Theme.entries.last())) { HomeDash.changeTheme(it) }
            }
            fun step(larger: Boolean) = DashItem(ItemKey(if (larger) ":larger" else ":smaller", closes = false), ItemLook.Step(larger)) {
                HomeDash.stepScale(if (larger) 1 else -1)
            }
            val (larger, smaller) = step(true) to step(false)
            listOf(
                choices(QuickSetting.THEME, theme.name, themes),
                DashItem(
                    ItemKey(QuickSetting.SCALE.name, inside = Inside.Steps(larger.key, smaller.key)),
                    ItemLook.Scale(scale, within == QuickSetting.SCALE.name), listOf(larger, smaller),
                ),
            )
        }
        val confirm = DashItem(ItemKey(":confirm"), ItemLook.Choice(R.string.confirm, current = false, last = false)) { HomeDash.disconnect() }
        val cancel = DashItem(ItemKey(":cancel", closes = false), ItemLook.Choice(R.string.cancel, current = false, last = true))
        return listOfNotNull(mapping) + display.orEmpty() +
            choices(QuickSetting.DISCONNECT, confirm.key.name, listOf(confirm, cancel))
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
            ) { if (group.readable) Notifications.markRead(group) else Notifications.dismiss(group) },
        )
    }
}

/** On the phone remote, by touch. What's chosen there opens on the device. */
object PhoneDash : DashScreen(DashState.Closed(0), keyed = false) {
    override val covered get() = true
}

internal val LocalDash = staticCompositionLocalOf<DashScreen> { HomeDash }
