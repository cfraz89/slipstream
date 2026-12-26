package io.github.cfraz89.slipstream.launcher

import io.github.cfraz89.slipstream.ui.R as UiR

/** In order down the overlay; up from the first wraps to the last. */
enum class Section(val title: Int, val icon: Int) {
    APPS(R.string.apps, UiR.drawable.ic_sl_shortcuts),
    MEDIA(R.string.media, UiR.drawable.ic_sl_play),
    NOTIFICATIONS(R.string.notifications, UiR.drawable.ic_sl_bell),
    ASSISTANT(R.string.assistant, UiR.drawable.ic_sl_mic),
    ALL_APPS(R.string.all_apps, UiR.drawable.ic_sl_apps),
}

/** A device's button, by where it is on the pad. */
enum class OverlayKey { UP, DOWN, IN, OUT, MIDDLE }

/** What's highlighted. */
sealed interface Place {
    val section: Section

    data class OnSection(override val section: Section) : Place

    /** A run of [Section.ALL_APPS]' items under one initial. */
    data class OnLetter(val letter: String) : Place {
        override val section get() = Section.ALL_APPS
    }

    /** [index] stands in once [key] has gone. */
    data class OnItem(override val section: Section, val key: String, val index: Int) : Place
}

sealed interface OverlayState {
    /** [since] in uptime ms. */
    data class Closed(val since: Long) : OverlayState

    data class Open(val place: Place = Place.OnSection(Section.entries.first())) : OverlayState
}

sealed interface OverlayEffect {
    /** Runs the item. */
    data class Choose(val section: Section, val key: String) : OverlayEffect
    data object Assistant : OverlayEffect
    data object PreviousApp : OverlayEffect
}

/** [name] tells whether it closes the overlay. */
data class ItemKey(val name: String, val closes: Boolean = true)

/** Keys of what each section lists; [letters] group [Section.ALL_APPS]', empty when it's too short to need them. */
class OverlayKeys(
    val items: Map<Section, List<ItemKey>>,
    val letters: List<Pair<String, List<String>>> = emptyList(),
    val previousApp: Boolean = false,
) {
    fun of(section: Section) = items[section].orEmpty()

    fun letterOf(key: String) = letters.firstOrNull { (_, keys) -> key in keys }?.first

    /** Where [place]'s item is now; null if its section is empty. */
    fun indexOf(place: Place.OnItem): Int? {
        val all = of(place.section)
        if (all.isEmpty()) return null
        return all.indexOfFirst { it.name == place.key }.takeIf { it >= 0 } ?: place.index.coerceIn(all.indices)
    }
}

data class OverlayOutcome(val state: OverlayState, val effect: OverlayEffect? = null)

/** The overlay's keys, as a pure function of what it shows. */
object OverlayNavigation {
    /** For an app being opened to come up. */
    const val SETTLE_MS = 4_000L

    /** [covered]: an app is behind the overlay, so it can close. */
    fun press(open: OverlayState.Open, key: OverlayKey, keys: OverlayKeys, covered: Boolean, now: Long): OverlayOutcome {
        val closed = OverlayState.Closed(now)
        fun at(place: Place) = OverlayOutcome(OverlayState.Open(place))
        fun item(section: Section, index: Int) = at(Place.OnItem(section, keys.of(section)[index].name, index))
        return when (val place = open.place) {
            is Place.OnSection -> when (key) {
                OverlayKey.UP -> at(Place.OnSection(Section.entries.step(place.section.ordinal, -1)))
                OverlayKey.DOWN -> at(Place.OnSection(Section.entries.step(place.section.ordinal, 1)))
                OverlayKey.IN -> when {
                    place.section == Section.ASSISTANT -> OverlayOutcome(closed, OverlayEffect.Assistant)
                    keys.of(place.section).isEmpty() -> OverlayOutcome(open)
                    place.section == Section.ALL_APPS && keys.letters.isNotEmpty() -> at(Place.OnLetter(keys.letters.first().first))
                    else -> item(place.section, 0)
                }
                OverlayKey.OUT -> OverlayOutcome(if (covered) closed else open)
                OverlayKey.MIDDLE -> if (keys.previousApp) OverlayOutcome(closed, OverlayEffect.PreviousApp) else OverlayOutcome(open)
            }
            is Place.OnLetter -> {
                val letter = keys.letters.indexOfFirst { it.first == place.letter }.coerceAtLeast(0)
                when (key) {
                    OverlayKey.UP -> at(Place.OnLetter(keys.letters.step(letter, -1).first))
                    OverlayKey.DOWN -> at(Place.OnLetter(keys.letters.step(letter, 1).first))
                    OverlayKey.OUT -> at(Place.OnSection(place.section))
                    OverlayKey.IN, OverlayKey.MIDDLE -> {
                        val first = keys.letters[letter].second.first()
                        item(place.section, keys.of(place.section).indexOfFirst { it.name == first })
                    }
                }
            }
            is Place.OnItem -> {
                val all = keys.of(place.section)
                val index = keys.indexOf(place) ?: return at(Place.OnSection(place.section))
                when (key) {
                    OverlayKey.UP -> item(place.section, (index - 1).mod(all.size))
                    OverlayKey.DOWN -> item(place.section, (index + 1).mod(all.size))
                    OverlayKey.OUT -> {
                        val letter = if (place.section == Section.ALL_APPS) keys.letterOf(all[index].name) else null
                        at(letter?.let { Place.OnLetter(it) } ?: Place.OnSection(place.section))
                    }
                    OverlayKey.IN, OverlayKey.MIDDLE -> OverlayOutcome(
                        if (all[index].closes) closed else OverlayState.Open(Place.OnItem(place.section, all[index].name, index)),
                        OverlayEffect.Choose(place.section, all[index].name),
                    )
                }
            }
        }
    }

    /** As an app comes up ([covered], and [was] not) the overlay gives way; with none, it returns. */
    fun settle(state: OverlayState, was: Boolean, covered: Boolean, now: Long): OverlayState = when (state) {
        is OverlayState.Open -> if (covered && !was) OverlayState.Closed(now) else state
        is OverlayState.Closed -> if (!covered && now - state.since >= SETTLE_MS) OverlayState.Open() else state
    }

    private fun <T> List<T>.step(from: Int, by: Int) = this[(from + by).mod(size)]
}

/** The apps last in front, latest first. */
object AppHistory {
    private const val KEPT = 12

    fun visited(history: List<String>, app: String) = (listOf(app) + (history - app)).take(KEPT)

    /** The app before [current] among those [installed], else the first favourite that isn't it. */
    fun previous(history: List<String>, current: String?, favourites: List<String>, installed: (String) -> Boolean) =
        (history + favourites).firstOrNull { it != current && installed(it) }
}
