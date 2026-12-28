package io.github.cfraz89.slipstream.launcher

/** What a press does, as the overlay's bottom row has it. */
enum class OverlayHint(val title: Int) {
    NEXT(R.string.hint_next),
    PREVIOUS(R.string.hint_previous),
    SELECT(R.string.hint_select),
    PLAY(R.string.hint_play),
    NEXT_MENU(R.string.hint_next_menu),
    PREVIOUS_MENU(R.string.hint_previous_menu),
    CLOSE(R.string.close),
    /** Opens the overlay over an app. */
    HOME(R.string.hint_home);

    companion object {
        private val ORDER =
            listOf(OverlayKey.DOWN, OverlayKey.UP, OverlayKey.IN, OverlayKey.NEXT_MENU, OverlayKey.PREVIOUS_MENU, OverlayKey.OUT)

        /**
         * What [pad]'s presses do in [section], and the one that opens the overlay. [last]: it's the last menu.
         * [covered]: the overlay can close.
         */
        fun of(pad: OverlayPad, section: Section, last: Boolean, covered: Boolean): Map<PadPress, List<OverlayHint>> {
            val here = ORDER.mapNotNull { key ->
                val press = pad.keys[key] ?: return@mapNotNull null
                hint(key, section, last, covered)?.let { press to it }
            }
            return (here + listOfNotNull(pad.current.opener?.let { it to HOME })).groupBy({ it.first }, { it.second })
                .mapValues { (_, hints) -> if (HOME in hints) hints - CLOSE else hints }
        }

        private fun hint(key: OverlayKey, section: Section, last: Boolean, covered: Boolean) = when (key) {
            OverlayKey.DOWN -> NEXT
            OverlayKey.UP -> PREVIOUS
            OverlayKey.IN -> if (section == Section.MEDIA) PLAY else SELECT
            OverlayKey.NEXT_MENU -> if (last && covered) CLOSE else NEXT_MENU
            OverlayKey.PREVIOUS_MENU -> PREVIOUS_MENU
            OverlayKey.OUT -> CLOSE.takeIf { covered }
        }
    }
}
