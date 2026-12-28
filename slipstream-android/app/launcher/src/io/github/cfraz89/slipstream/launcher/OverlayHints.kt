package io.github.cfraz89.slipstream.launcher

/** What a press does; the [quick] ones get between apps. */
enum class OverlayHint(val title: Int, val quick: Boolean = false) {
    /** Opens the overlay over an app. */
    HOME(R.string.hint_home, quick = true),
    /** Drawn as the app. */
    LAST_APP(R.string.hint_select, quick = true),
    NEXT(R.string.hint_next),
    PREVIOUS(R.string.hint_previous),
    SELECT(R.string.hint_select),
    PLAY(R.string.hint_play),
    NEXT_MENU(R.string.hint_next_menu),
    PREVIOUS_MENU(R.string.hint_previous_menu),
    CLOSE(R.string.close);

    companion object {
        private val ORDER =
            listOf(OverlayKey.DOWN, OverlayKey.UP, OverlayKey.IN, OverlayKey.NEXT_MENU, OverlayKey.PREVIOUS_MENU, OverlayKey.OUT)

        /**
         * What [pad]'s presses do in [section], and the one that opens the overlay. [lastApp]: the last app is highlighted.
         * [last]: it's the last menu. [covered]: the overlay can close.
         */
        fun of(pad: OverlayPad, section: Section, lastApp: Boolean, last: Boolean, covered: Boolean): List<Pair<PadPress, OverlayHint>> {
            val opener = pad.current.opener
            val here = ORDER.mapNotNull { key ->
                val press = pad.keys[key] ?: return@mapNotNull null
                hint(key, section, lastApp, last, covered)?.let { press to it }
            }
            return listOfNotNull(opener?.let { it to HOME }) + here.filterNot { (press, hint) -> press == opener && hint == CLOSE }
        }

        private fun hint(key: OverlayKey, section: Section, lastApp: Boolean, last: Boolean, covered: Boolean) = when (key) {
            OverlayKey.DOWN -> NEXT
            OverlayKey.UP -> PREVIOUS
            OverlayKey.IN -> if (section == Section.MEDIA) PLAY else if (lastApp) LAST_APP else SELECT
            OverlayKey.NEXT_MENU -> if (last && covered) CLOSE else NEXT_MENU
            OverlayKey.PREVIOUS_MENU -> PREVIOUS_MENU
            OverlayKey.OUT -> CLOSE.takeIf { covered }
        }
    }
}
