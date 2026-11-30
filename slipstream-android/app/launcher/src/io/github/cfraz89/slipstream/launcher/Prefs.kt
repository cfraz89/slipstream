package io.github.cfraz89.slipstream.launcher

import android.content.Context
import android.content.SharedPreferences

/** What the home screen shows above the apps, each a profile's setting. */
enum class HomePart(private val pref: String, val title: String) {
    CLOCK("home_clock", "Clock"),
    WEATHER("home_weather", "Weather"),
    MEDIA("home_media", "Media");

    fun shown(context: Context) = Prefs.profile(context).getBoolean(pref, true)

    fun setShown(context: Context, on: Boolean) {
        Prefs.profile(context).edit().putBoolean(pref, on).apply()
    }
}

/** Every user-adjustable number, with its bounds. */
object Prefs {
    private const val FILE = "slipstream_launcher"

    private const val KEY_COLUMNS = "grid_columns"
    private const val KEY_ROWS = "grid_rows"
    private const val KEY_RECENTS = "recent_count"

    const val DEFAULT_COLUMNS = 3
    const val DEFAULT_ROWS = 2
    const val DEFAULT_RECENTS = 4

    const val MIN_COLUMNS = 1
    const val MAX_COLUMNS = 8
    const val MIN_ROWS = 1
    const val MAX_ROWS = 6
    const val MIN_RECENTS = 0
    const val MAX_RECENTS = 8

    fun get(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The settings of the profile in use, which the app supplies; the launcher's own until it does. */
    @JvmStatic
    var profile: (Context) -> SharedPreferences = ::get

    fun columns(context: Context): Int = int(context, KEY_COLUMNS, DEFAULT_COLUMNS)

    fun rows(context: Context): Int = int(context, KEY_ROWS, DEFAULT_ROWS)

    fun recentCount(context: Context): Int = int(context, KEY_RECENTS, DEFAULT_RECENTS)

    /** The profile's value, else the one set before these were a profile's, else [fallback]. */
    private fun int(context: Context, key: String, fallback: Int) =
        profile(context).getInt(key, get(context).getInt(key, fallback))

    /** Likewise, for a string. */
    fun string(context: Context, key: String, fallback: String): String =
        profile(context).getString(key, null) ?: get(context).getString(key, null) ?: fallback

    fun slotCount(context: Context): Int = columns(context) * rows(context)

    fun setColumns(context: Context, value: Int) =
        put(context, KEY_COLUMNS, value.coerceIn(MIN_COLUMNS, MAX_COLUMNS))

    fun setRows(context: Context, value: Int) =
        put(context, KEY_ROWS, value.coerceIn(MIN_ROWS, MAX_ROWS))

    fun setRecentCount(context: Context, value: Int) =
        put(context, KEY_RECENTS, value.coerceIn(MIN_RECENTS, MAX_RECENTS))

    private fun put(context: Context, key: String, value: Int) {
        profile(context).edit().putInt(key, value).apply()
    }
}
