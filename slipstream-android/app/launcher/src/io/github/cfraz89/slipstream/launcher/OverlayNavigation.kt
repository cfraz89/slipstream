package io.github.cfraz89.slipstream.launcher

import io.github.cfraz89.slipstream.ui.R as UiR

/** The overlay's menus, in the order the middle button goes through them, and round again. */
enum class Section(val title: Int, val icon: Int) {
    APPS(R.string.apps, UiR.drawable.ic_sl_shortcuts),
    ALL_APPS(R.string.all_apps, UiR.drawable.ic_sl_apps),
    NOTIFICATIONS(R.string.notifications, UiR.drawable.ic_sl_bell),
    MEDIA(R.string.media, UiR.drawable.ic_sl_play),
    ;

    val next get() = entries[(ordinal + 1) % entries.size]
}

/** A device's button, by where it is on the pad. */
enum class OverlayKey { UP, DOWN, IN, OUT, MIDDLE }

/** What's highlighted. */
sealed interface Place {
    val section: Section

    /** Where [section] starts, until moved from: see [OverlayKeys.indexOf]. */
    data class Start(override val section: Section) : Place

    /** [index] stands in once [key] has gone. */
    data class OnItem(override val section: Section, val key: String, val index: Int) : Place
}

sealed interface OverlayState {
    /** [since] in uptime ms. */
    data class Closed(val since: Long) : OverlayState

    data class Open(val place: Place = Place.Start(Section.entries.first())) : OverlayState
}

/** [name] tells whether it closes the overlay. */
data class ItemKey(val name: String, val closes: Boolean = true)

/** Runs [key] of [section]. */
data class OverlayChoice(val section: Section, val key: String)

/** Keys of what each section lists; [Section.APPS] starts on [previousApp]. */
class OverlayKeys(private val items: Map<Section, List<ItemKey>>, private val previousApp: String? = null) {
    fun of(section: Section) = items[section].orEmpty()

    /** Where [place] is now; null if its section is empty. */
    fun indexOf(place: Place): Int? {
        val all = of(place.section)
        if (all.isEmpty()) return null
        fun at(key: String?) = all.indexOfFirst { it.name == key }.takeIf { it >= 0 }
        return when (place) {
            is Place.Start -> at(previousApp.takeIf { place.section == Section.APPS }) ?: 0
            is Place.OnItem -> at(place.key) ?: place.index.coerceIn(all.indices)
        }
    }
}

data class OverlayOutcome(val state: OverlayState, val choice: OverlayChoice? = null)

/** The overlay's keys, as a pure function of what it shows. */
object OverlayNavigation {
    /** For an app being opened to come up. */
    const val SETTLE_MS = 4_000L

    /** [covered]: an app is behind the overlay, so it can close. */
    fun press(open: OverlayState.Open, key: OverlayKey, keys: OverlayKeys, covered: Boolean, now: Long): OverlayOutcome {
        val section = open.place.section
        val all = keys.of(section)
        val index = keys.indexOf(open.place)
        fun item(at: Int) = OverlayState.Open(Place.OnItem(section, all[at].name, at))
        return when (key) {
            OverlayKey.MIDDLE -> OverlayOutcome(OverlayState.Open(Place.Start(section.next)))
            OverlayKey.OUT -> OverlayOutcome(if (covered) OverlayState.Closed(now) else open)
            OverlayKey.UP -> OverlayOutcome(if (index == null) open else item((index - 1).mod(all.size)))
            OverlayKey.DOWN -> OverlayOutcome(if (index == null) open else item((index + 1).mod(all.size)))
            OverlayKey.IN -> if (index == null) OverlayOutcome(open) else OverlayOutcome(
                if (all[index].closes) OverlayState.Closed(now) else item(index),
                OverlayChoice(section, all[index].name),
            )
        }
    }

    /** As an app comes up ([covered], and [was] not) the overlay gives way; with none, it returns. */
    fun settle(state: OverlayState, was: Boolean, covered: Boolean, now: Long): OverlayState = when (state) {
        is OverlayState.Open -> if (covered && !was) OverlayState.Closed(now) else state
        is OverlayState.Closed -> if (!covered && now - state.since >= SETTLE_MS) OverlayState.Open() else state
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
