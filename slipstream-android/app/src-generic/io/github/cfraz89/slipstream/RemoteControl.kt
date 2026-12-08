package io.github.cfraz89.slipstream

import android.content.Context

/** Tiles the phone remote can show. */
enum class RemoteControl(private val legacyPref: String, val title: String, val icon: Int, private val byDefault: Boolean) {
    /** Slipstream mode only; always a row of its own. */
    APPS("remote_apps", "Apps", R.drawable.ic_sl_apps, true),
    DPAD("remote_dpad", "D-pad", R.drawable.ic_sl_dpad, false),
    MEDIA("remote_media", "Media buttons", R.drawable.ic_sl_music, false),
    BUTTONS("remote_buttons_shown", "Remote buttons", R.drawable.ic_sl_remote, false),
    NAV("remote_nav", "System navigation", R.drawable.ic_sl_home, true);

    fun shown(context: Context) = rows(context).any { this in it }

    companion object {
        private const val ROWS = "remote_rows"

        /** Top to bottom, each row's tiles sharing its width left to right; tiles in none are hidden. */
        fun rows(context: Context): List<List<RemoteControl>> {
            val prefs = Variant.prefs(context)
            val saved = prefs.getString(ROWS, null)
                ?: return entries.filter { prefs.getBoolean(it.legacyPref, it.byDefault) }.map { listOf(it) }
            return saved.split(';').map { row -> row.split(',').mapNotNull { name -> entries.firstOrNull { it.name == name } } }
                .filter { it.isNotEmpty() }
        }

        fun setRows(context: Context, rows: List<List<RemoteControl>>) {
            Variant.prefs(context).edit()
                .putString(ROWS, rows.filter { it.isNotEmpty() }.joinToString(";") { row -> row.joinToString(",") { it.name } })
                .apply()
        }
    }
}
