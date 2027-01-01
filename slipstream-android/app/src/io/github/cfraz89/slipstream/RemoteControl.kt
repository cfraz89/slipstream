package io.github.cfraz89.slipstream

import android.content.Context
import androidx.annotation.StringRes

/** Tiles the phone remote can show. */
enum class RemoteControl(
    private val legacyPrefs: List<String>, @StringRes val title: Int, val icon: Int, private val byDefault: Boolean,
) {
    /** The device's, whether or not it's on there. Slipstream mode only; always a row of its own. */
    NAVBAR(listOf("remote_apps"), R.string.navbar, R.drawable.ic_sl_bar_edge, true),
    /** D-pads and buttons; see [RemoteLayout]. */
    REMOTE(listOf("remote_dpad", "remote_buttons_shown"), R.string.remote, R.drawable.ic_sl_remote, false),
    MEDIA(listOf("remote_media"), R.string.remote_media, R.drawable.ic_sl_music, false),
    NAV(listOf("remote_nav"), R.string.remote_nav, R.drawable.ic_sl_home, true),
    /** The device's, as they're mapped. Slipstream mode only. */
    SWITCHGEAR(emptyList(), R.string.switchgear, R.drawable.ic_sl_dpad, false);

    private val solo get() = this == NAVBAR || this == NAV || this == SWITCHGEAR

    /** Android Auto has neither a navbar nor mappings. */
    val slipstreamOnly get() = this == NAVBAR || this == SWITCHGEAR

    fun canJoin(row: List<RemoteControl>) = !solo && row.size == 1 && !row.single().solo && this !in row

    fun shown(context: Context) = rows(context).any { this in it }

    companion object {
        private const val ROWS = "remote_rows"
        /** Names 0.9 saved. */
        private val SAVED = mapOf("DPAD" to REMOTE, "BUTTONS" to REMOTE, "APPS" to NAVBAR)

        /** Top to bottom, each row's tiles sharing its width left to right; tiles in none are hidden. */
        fun rows(context: Context): List<List<RemoteControl>> {
            val prefs = Profiles.prefs(context)
            val saved = prefs.getString(ROWS, null)
                ?: return entries.filter { c -> c.legacyPrefs.any { prefs.getBoolean(it, c.byDefault) } }.map { listOf(it) }
            val seen = mutableSetOf<RemoteControl>()
            return saved.split(';').flatMap { row ->
                val tiles = row.split(',').mapNotNull { name ->
                    (SAVED[name] ?: entries.firstOrNull { it.name == name })?.takeIf(seen::add)
                }
                if (tiles.size == 2 && tiles.last().canJoin(tiles.take(1))) listOf(tiles) else tiles.map { listOf(it) }
            }
        }

        fun setRows(context: Context, rows: List<List<RemoteControl>>) {
            Profiles.prefs(context).edit()
                .putString(ROWS, rows.filter { it.isNotEmpty() }.joinToString(";") { row -> row.joinToString(",") { it.name } })
                .apply()
        }
    }
}
