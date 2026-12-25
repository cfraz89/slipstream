package io.github.cfraz89.slipstream.launcher

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private const val FILE = "slipstream_launcher"

    fun get(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Supplied by the app. */
    @JvmStatic
    var profile: (Context) -> SharedPreferences = ::get

    fun string(context: Context, key: String, fallback: String): String =
        profile(context).getString(key, null) ?: get(context).getString(key, null) ?: fallback
}
