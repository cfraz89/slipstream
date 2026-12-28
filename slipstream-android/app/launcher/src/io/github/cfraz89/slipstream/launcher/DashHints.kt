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
    CLOSE(R.string.close);

    companion object {
        private val ORDER =
            listOf(DashKey.DOWN, DashKey.UP, DashKey.IN, DashKey.NEXT_MENU, DashKey.PREVIOUS_MENU, DashKey.OUT)

        /**
         * What [pad]'s presses do in [section], and the one that opens the dash. [last]: it's the last menu.
         * [covered]: the dash can close.
         */
        fun of(pad: DashPad, section: Section, last: Boolean, covered: Boolean): List<Pair<PadPress, DashHint>> {
            val opener = pad.current.opener
            val here = ORDER.mapNotNull { key ->
                val press = pad.keys[key] ?: return@mapNotNull null
                hint(key, section, last, covered)?.let { press to it }
            }
            return listOfNotNull(opener?.let { it to HOME }) + here.filterNot { (press, hint) -> press == opener && hint == CLOSE }
        }

        private fun hint(key: DashKey, section: Section, last: Boolean, covered: Boolean) = when (key) {
            DashKey.DOWN -> NEXT
            DashKey.UP -> PREVIOUS
            DashKey.IN -> if (section == Section.MEDIA) PLAY else SELECT
            DashKey.NEXT_MENU -> if (last && covered) CLOSE else NEXT_MENU
            DashKey.PREVIOUS_MENU -> PREVIOUS_MENU
            DashKey.OUT -> CLOSE.takeIf { covered }
        }
    }
}
