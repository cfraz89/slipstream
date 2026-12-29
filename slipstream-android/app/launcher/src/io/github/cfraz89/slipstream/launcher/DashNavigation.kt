package io.github.cfraz89.slipstream.launcher

import io.github.cfraz89.slipstream.ui.R as UiR

/** The dash's menus, in order, and round again. */
enum class Section(val title: Int, val icon: Int) {
    SHORTCUTS(R.string.shortcuts, UiR.drawable.ic_sl_shortcuts),
    ALL_APPS(R.string.all_apps, UiR.drawable.ic_sl_apps),
    NOTIFICATIONS(R.string.notifications, UiR.drawable.ic_sl_bell),
    MEDIA(R.string.media, UiR.drawable.ic_sl_music),
    SETTINGS(R.string.settings, UiR.drawable.ic_sl_settings);

    /** The section [by] places after this, going round. */
    fun after(by: Int) = entries[(ordinal + by).mod(entries.size)]

    val isLast get() = this == entries.last()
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

    /** In the layer of the item named [item], on its [key]; null where it starts, or has only [Inside.Steps]. */
    data class Within(override val section: Section, val item: String, val key: String? = null) : Place
}

sealed interface DashState {
    /** [since] in uptime ms. */
    data class Closed(val since: Long) : DashState

    /** [place] is null until something's pressed: [DashNavigation.start], which follows the mode. */
    data class Open(val place: Place? = null) : DashState
}

/** An item's layer, which in goes into and out leaves. */
sealed interface Inside {
    val keys: List<ItemKey>

    /** Choosing one leaves the layer; [starts] has the name it starts on. */
    data class Choices(override val keys: List<ItemKey>, val starts: String) : Inside

    /** Up and down run [up] and [down], with nothing to highlight; in leaves too. */
    data class Steps(val up: ItemKey, val down: ItemKey) : Inside {
        override val keys get() = listOf(up, down)
    }
}

/**
 * [closes]: running it closes the dash; else the highlight goes to the item named [then].
 * Names are unique in a section, layers included.
 */
data class ItemKey(val name: String, val closes: Boolean = true, val then: String = name, val inside: Inside? = null)

/** Runs [key] of [section]. */
data class DashChoice(val section: Section, val key: String)

/** The keys each section shows; [starts] has the one it starts on, if not its first, and [columns] a grid's. */
class DashKeys(
    private val items: Map<Section, List<ItemKey>>,
    private val starts: Map<Section, String> = emptyMap(),
    private val columns: Map<Section, Int> = emptyMap(),
) {
    fun of(section: Section) = items[section].orEmpty()

    fun columns(section: Section) = columns[section] ?: 1

    /** Where [place] is now, or the item whose layer it's in; null if its section is empty. */
    fun indexOf(place: Place): Int? {
        val all = of(place.section)
        if (all.isEmpty()) return null
        fun at(key: String?) = all.indexOfFirst { it.name == key }.takeIf { it >= 0 }
        return when (place) {
            is Place.OnMenu, is Place.Start -> at(starts[place.section]) ?: 0
            is Place.OnItem -> at(place.key) ?: place.index.coerceIn(all.indices)
            is Place.Within -> at(place.item) ?: 0
        }
    }

    /** The layer [place] is in; null in none, or once it has gone. */
    fun inside(place: Place): Inside? = (place as? Place.Within)?.let { at -> of(at.section).firstOrNull { it.name == at.item }?.inside }

    /** The name of what's highlighted at [place], a layer's item for its [Inside.Steps]. */
    fun highlighted(place: Place): String? {
        val item = indexOf(place)?.let { of(place.section)[it].name }
        val inside = inside(place) as? Inside.Choices ?: return item
        val key = (place as? Place.Within)?.key ?: inside.starts
        return (inside.keys.firstOrNull { it.name == key } ?: inside.keys.firstOrNull())?.name ?: item
    }
}

data class DashOutcome(val state: DashState, val choice: DashChoice? = null)

/** The dash's keys, as a pure function of what it shows. */
object DashNavigation {
    /** For an app being opened to come up. */
    const val SETTLE_MS = 4_000L

    /** Where the dash opens. [layered]: menus are changed only in the menu bar, for buttons with no left and right. */
    fun start(layered: Boolean) = Section.entries.first().let { if (layered) Place.OnMenu(it) else Place.Start(it) }

    /** [covered]: an app is behind the dash, so it can close. */
    fun press(place: Place, key: DashKey, keys: DashKeys, covered: Boolean, now: Long): DashOutcome {
        val section = place.section
        val open = DashState.Open(place)
        val closed = if (covered) DashState.Closed(now) else open
        fun menu(by: Int) = section.after(by).let { DashState.Open(if (place is Place.OnMenu) Place.OnMenu(it) else Place.Start(it)) }
        beside(place, key, keys)?.let { return DashOutcome(DashState.Open(it)) }
        return when (key) {
            DashKey.CLOSE -> DashOutcome(closed)
            DashKey.NEXT_MENU -> DashOutcome(if (covered && section.isLast) closed else menu(1))
            DashKey.PREVIOUS_MENU -> DashOutcome(menu(-1))
            DashKey.UP, DashKey.DOWN, DashKey.IN, DashKey.OUT -> when (place) {
                is Place.OnMenu -> DashOutcome(
                    when (key) {
                        DashKey.UP -> menu(-1)
                        DashKey.DOWN -> menu(1)
                        DashKey.IN -> if (keys.of(section).isEmpty()) open else DashState.Open(Place.Start(section))
                        else -> closed
                    },
                )
                is Place.Within -> pressWithin(place, key, keys, now)
                is Place.Start, is Place.OnItem -> pressIn(place, key, keys, now)
            }
        }
    }

    /** Along a grid's row; null at its ends, where the menu changes. */
    private fun beside(place: Place, key: DashKey, keys: DashKeys): Place? {
        if (place !is Place.Start && place !is Place.OnItem) return null
        val by = when (key) {
            DashKey.NEXT_MENU -> 1
            DashKey.PREVIOUS_MENU -> -1
            else -> return null
        }
        val columns = keys.columns(place.section)
        val from = keys.indexOf(place) ?: return null
        val to = from + by
        val all = keys.of(place.section)
        return if (to in all.indices && to / columns == from / columns) Place.OnItem(place.section, all[to].name, to) else null
    }

    /** A row [down] or up, going round; the last item where its row is short. */
    private fun rowFrom(index: Int, size: Int, columns: Int, down: Boolean): Int {
        val rows = (size + columns - 1) / columns
        val row = (index / columns + if (down) 1 else -1).mod(rows)
        return (row * columns + index % columns).coerceAtMost(size - 1)
    }

    /** Among the items. */
    private fun pressIn(place: Place, key: DashKey, keys: DashKeys, now: Long): DashOutcome {
        val section = place.section
        val open = DashState.Open(place)
        if (key == DashKey.OUT) return DashOutcome(DashState.Open(Place.OnMenu(section)))
        val all = keys.of(section)
        if (section == Section.MEDIA) {
            return DashOutcome(open, MediaKeys.of(key)?.takeIf { control -> all.any { it.name == control } }?.let { DashChoice(section, it) })
        }
        val index = keys.indexOf(place) ?: return DashOutcome(open)
        if (key == DashKey.IN) return choose(place, all[index].name, keys, now)
        val to = rowFrom(index, all.size, keys.columns(section), down = key == DashKey.DOWN)
        return DashOutcome(DashState.Open(Place.OnItem(section, all[to].name, to)))
    }

    /** In an item's layer. */
    private fun pressWithin(place: Place.Within, key: DashKey, keys: DashKeys, now: Long): DashOutcome {
        val section = place.section
        val out = DashOutcome(DashState.Open(Place.OnItem(section, place.item, keys.indexOf(place) ?: 0)))
        if (key == DashKey.OUT) return out
        return when (val inside = keys.inside(place)) {
            null -> out
            is Inside.Steps -> when (key) {
                DashKey.UP -> choose(place, inside.up.name, keys, now)
                DashKey.DOWN -> choose(place, inside.down.name, keys, now)
                else -> out
            }
            is Inside.Choices -> {
                val on = keys.highlighted(place)
                val index = inside.keys.indexOfFirst { it.name == on }
                when {
                    index < 0 -> out
                    key == DashKey.IN -> choose(place, inside.keys[index].name, keys, now)
                    else -> {
                        val to = (index + if (key == DashKey.UP) -1 else 1).mod(inside.keys.size)
                        DashOutcome(DashState.Open(place.copy(key = inside.keys[to].name)))
                    }
                }
            }
        }
    }

    /** At [place], runs or goes into the item named [name] of its section, or of one of its layers. */
    fun choose(place: Place, name: String, keys: DashKeys, now: Long): DashOutcome {
        val section = place.section
        val open = DashState.Open(place)
        val all = keys.of(section)
        val index = all.indexOfFirst { item -> item.name == name || item.inside?.keys.orEmpty().any { it.name == name } }
        val item = all.getOrNull(index) ?: return DashOutcome(open)
        val choice = DashChoice(section, name)
        val closed = DashOutcome(DashState.Closed(now), choice)
        if (item.name != name) return when (val inside = item.inside) {
            is Inside.Choices ->
                if (inside.keys.first { it.name == name }.closes) closed else DashOutcome(DashState.Open(Place.OnItem(section, item.name, index)), choice)
            is Inside.Steps, null -> DashOutcome(open, choice)
        }
        return when {
            item.inside != null -> DashOutcome(DashState.Open(Place.Within(section, item.name)))
            item.closes -> closed
            section == Section.MEDIA -> DashOutcome(open, choice)
            else -> {
                val then = all.indexOfFirst { it.name == item.then }.takeIf { it >= 0 } ?: index
                DashOutcome(DashState.Open(Place.OnItem(section, item.then, then)), choice)
            }
        }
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
