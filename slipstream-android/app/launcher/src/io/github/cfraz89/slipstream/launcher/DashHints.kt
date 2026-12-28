package io.github.cfraz89.slipstream.launcher

/** What a press does. */
enum class DashHint(val title: Int) {
    /** Opens the dash over an app. */
    HOME(R.string.hint_home),
    NEXT(R.string.hint_next),
    PREVIOUS(R.string.hint_previous),
    SELECT(R.string.hint_select),
    PLAY(R.string.hint_play),
    NEXT_MENU(R.string.hint_next_menu),
    PREVIOUS_MENU(R.string.hint_previous_menu),
    /** Out to the menu bar. */
    MENUS(R.string.hint_menus),
    LARGER(R.string.scale_larger),
    SMALLER(R.string.scale_smaller),
    DONE(R.string.hint_done),
    /** Out of a layer. */
    BACK(R.string.back),
    CLOSE(R.string.close);

    companion object {
        private val ORDER = listOf(
            DashKey.DOWN, DashKey.UP, DashKey.IN, DashKey.NEXT_MENU, DashKey.PREVIOUS_MENU, DashKey.OUT, DashKey.CLOSE,
        )

        /**
         * What [pad]'s presses do at [place], in the layer [inside] if any, and the one that opens the dash.
         * [covered]: the dash can close.
         */
        fun of(pad: DashPad, place: Place, inside: Inside?, covered: Boolean): List<Pair<PadPress, DashHint>> {
            val opener = pad.current.opener
            val here = ORDER.mapNotNull { key ->
                val press = pad.keys[key] ?: return@mapNotNull null
                hint(key, place, inside, covered)?.let { press to it }
            }
            return listOfNotNull(opener?.let { it to HOME }) +
                here.filterNot { (press, hint) -> press == opener && hint == CLOSE }.distinctBy { it.second }
        }

        private fun hint(key: DashKey, place: Place, inside: Inside?, covered: Boolean) = if (place is Place.OnMenu) when (key) {
            DashKey.DOWN -> NEXT_MENU
            DashKey.UP -> PREVIOUS_MENU
            DashKey.IN -> SELECT
            DashKey.OUT, DashKey.CLOSE -> CLOSE.takeIf { covered }
            DashKey.NEXT_MENU, DashKey.PREVIOUS_MENU -> null
        } else when (key) {
            DashKey.DOWN -> if (inside is Inside.Steps) SMALLER else NEXT
            DashKey.UP -> if (inside is Inside.Steps) LARGER else PREVIOUS
            DashKey.IN -> when {
                inside is Inside.Steps -> DONE
                place.section == Section.MEDIA -> PLAY
                else -> SELECT
            }
            DashKey.NEXT_MENU -> if (place.section.isLast && covered) CLOSE else NEXT_MENU
            DashKey.PREVIOUS_MENU -> PREVIOUS_MENU
            DashKey.OUT -> if (inside == null) MENUS else BACK
            DashKey.CLOSE -> CLOSE.takeIf { covered }
        }
    }
}
