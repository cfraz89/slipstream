package io.github.cfraz89.slipstream.launcher

/** What a press does in the overlay, as its bottom row has it. */
enum class OverlayHint(val title: Int) {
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

        /** Those of [keys] that do something in [section]. [last]: it's the last menu. [covered]: the overlay can close. */
        fun of(keys: Set<OverlayKey>, section: Section, last: Boolean, covered: Boolean): List<Pair<OverlayKey, OverlayHint>> =
            ORDER.filter { it in keys }.mapNotNull { key -> hint(key, section, last, covered)?.let { key to it } }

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
