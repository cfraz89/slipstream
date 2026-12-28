package io.github.cfraz89.slipstream.launcher

import io.github.cfraz89.slipstream.ui.R as UiR

/** The dash's menus, in order, and round again. */
enum class Section(val title: Int, val icon: Int) {
    SHORTCUTS(R.string.shortcuts, UiR.drawable.ic_sl_shortcuts),
    ALL_APPS(R.string.all_apps, UiR.drawable.ic_sl_apps),
    NOTIFICATIONS(R.string.notifications, UiR.drawable.ic_sl_bell),
    MEDIA(R.string.media, UiR.drawable.ic_sl_music),
    /** For a device that has some. */
    BUTTONS(R.string.buttons, UiR.drawable.ic_sl_remote),
}

/** What a press on the device does in the dash. */
enum class DashKey { UP, DOWN, IN, OUT, NEXT_MENU, PREVIOUS_MENU, CLOSE }

/** The player's controls, stacked as the keys that work them are. */
object MediaKeys {
    const val PREVIOUS = ":previous"
    const val TOGGLE = ":toggle"
    const val NEXT = ":next"

    fun of(key: DashKey) = when (key) {
        DashKey.UP -> PREVIOUS
        DashKey.IN -> TOGGLE
        DashKey.DOWN -> NEXT
        DashKey.OUT, DashKey.NEXT_MENU, DashKey.PREVIOUS_MENU, DashKey.CLOSE -> null
    }
}

/** What's highlighted, outermost first: out goes up a layer, and from the first closes the dash. */
sealed interface Place {
    val section: Section

    /** [section] in the menu bar, its items shown with none highlighted. */
    data class OnMenu(override val section: Section) : Place

    /** Where [section] starts, until moved from: see [DashKeys.indexOf]. */
    data class Start(override val section: Section) : Place

    /** [index] stands in once [key] has gone. */
    data class OnItem(override val section: Section, val key: String, val index: Int) : Place
}

sealed interface DashState {
    /** [since] in uptime ms. */
    data class Closed(val since: Long) : DashState

    data class Open(val place: Place = Place.Start(Section.entries.first())) : DashState
}

/** [closes]: running it closes the dash; else the highlight goes to the item named [then]. */
data class ItemKey(val name: String, val closes: Boolean = true, val then: String = name)

/** Runs [key] of [section]. */
data class DashChoice(val section: Section, val key: String)

/** The keys each section shows; [starts] has the one it starts on, if not its first. */
class DashKeys(private val items: Map<Section, List<ItemKey>>, private val starts: Map<Section, String> = emptyMap()) {
    fun of(section: Section) = items[section].orEmpty()

    /** The section [by] places after [section]. */
    fun after(section: Section, by: Int): Section {
        val shown = Section.entries.filter { it in items }
        return if (shown.isEmpty()) section else shown[(shown.indexOf(section) + by).mod(shown.size)]
    }

    fun isLast(section: Section) = section == Section.entries.lastOrNull { it in items }

    /** Where [place] is now; null if its section is empty. */
    fun indexOf(place: Place): Int? {
        val all = of(place.section)
        if (all.isEmpty()) return null
        fun at(key: String?) = all.indexOfFirst { it.name == key }.takeIf { it >= 0 }
        return when (place) {
            is Place.OnMenu, is Place.Start -> at(starts[place.section]) ?: 0
            is Place.OnItem -> at(place.key) ?: place.index.coerceIn(all.indices)
        }
    }
}

data class DashOutcome(val state: DashState, val choice: DashChoice? = null)

/** The dash's keys, as a pure function of what it shows. */
object DashNavigation {
    /** For an app being opened to come up. */
    const val SETTLE_MS = 4_000L

    /** [covered]: an app is behind the dash, so it can close. */
    fun press(open: DashState.Open, key: DashKey, keys: DashKeys, covered: Boolean, now: Long): DashOutcome {
        val place = open.place
        val section = place.section
        val closed = if (covered) DashState.Closed(now) else open
        fun menu(by: Int) = keys.after(section, by).let { DashState.Open(if (place is Place.OnMenu) Place.OnMenu(it) else Place.Start(it)) }
        return when (key) {
            DashKey.CLOSE -> DashOutcome(closed)
            DashKey.NEXT_MENU -> DashOutcome(if (covered && keys.isLast(section)) closed else menu(1))
            DashKey.PREVIOUS_MENU -> DashOutcome(menu(-1))
            DashKey.UP, DashKey.DOWN, DashKey.IN, DashKey.OUT -> if (place !is Place.OnMenu) pressIn(open, key, keys, now) else DashOutcome(
                when (key) {
                    DashKey.UP -> menu(-1)
                    DashKey.DOWN -> menu(1)
                    DashKey.IN -> if (keys.of(section).isEmpty()) open else DashState.Open(Place.Start(section))
                    else -> closed
                },
            )
        }
    }

    /** Among the items. */
    private fun pressIn(open: DashState.Open, key: DashKey, keys: DashKeys, now: Long): DashOutcome {
        val section = open.place.section
        if (key == DashKey.OUT) return DashOutcome(DashState.Open(Place.OnMenu(section)))
        val all = keys.of(section)
        if (section == Section.MEDIA) {
            return DashOutcome(open, MediaKeys.of(key)?.takeIf { control -> all.any { it.name == control } }?.let { DashChoice(section, it) })
        }
        val index = keys.indexOf(open.place) ?: return DashOutcome(open)
        if (key == DashKey.IN) return DashOutcome(
            if (all[index].closes) DashState.Closed(now) else DashState.Open(after(section, all, index)),
            DashChoice(section, all[index].name),
        )
        val to = (index + if (key == DashKey.UP) -1 else 1).mod(all.size)
        return DashOutcome(DashState.Open(Place.OnItem(section, all[to].name, to)))
    }

    /** The highlight once the item at [index] has run, and stays open. */
    fun after(section: Section, all: List<ItemKey>, index: Int): Place {
        val then = all[index].then
        return Place.OnItem(section, then, all.indexOfFirst { it.name == then }.takeIf { it >= 0 } ?: index)
    }

    /** As an app comes up ([covered], and [was] not) the dash gives way; with none, it returns. */
    fun settle(state: DashState, was: Boolean, covered: Boolean, now: Long): DashState = when (state) {
        is DashState.Open -> if (covered && !was) DashState.Closed(now) else state
        is DashState.Closed -> if (!covered && now - state.since >= SETTLE_MS) DashState.Open() else state
    }
}

/** The apps last in front, latest first. */
object AppHistory {
    private const val KEPT = 12

    fun visited(history: List<String>, app: String) = (listOf(app) + (history - app)).take(KEPT)

    /** Of the apps [listed], the last before [current], else the first that isn't it. */
    fun previous(history: List<String>, current: String?, listed: List<String>) =
        (history.filter { it in listed } + listed).firstOrNull { it != current }
}
