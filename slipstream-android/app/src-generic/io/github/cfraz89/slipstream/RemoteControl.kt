package io.github.cfraz89.slipstream

import android.content.Context

/** Controls the phone remote shows. */
enum class RemoteControl(private val pref: String, val title: String, val icon: Int, private val byDefault: Boolean) {
    /** Slipstream mode only. */
    APPS("remote_apps", "Apps", R.drawable.ic_sl_apps, true),
    DPAD("remote_dpad", "D-pad", R.drawable.ic_sl_dpad, false),
    MEDIA("remote_media", "Media buttons", R.drawable.ic_sl_music, false),
    NAV("remote_nav", "Back and home", R.drawable.ic_sl_home, true),
    BUTTONS("remote_buttons_shown", "Remote buttons", R.drawable.ic_sl_remote, false);

    fun shown(context: Context) = Variant.prefs(context).getBoolean(pref, byDefault)

    fun setShown(context: Context, on: Boolean) {
        Variant.prefs(context).edit().putBoolean(pref, on).apply()
    }

    companion object {
        fun shown(context: Context) = entries.filter { it.shown(context) }.toSet()
    }
}
