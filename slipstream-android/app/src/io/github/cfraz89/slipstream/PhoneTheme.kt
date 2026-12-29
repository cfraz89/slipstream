package io.github.cfraz89.slipstream

import android.content.Context
import io.github.cfraz89.slipstream.launcher.Theme

/** The phone's dark theme setting, by `cmd uimode night`'s names: [before] the session's [set]. */
data class BorrowedNight(val before: String, val set: String) {
    /** [keep] is null with nothing to give back. */
    data class Change(val keep: BorrowedNight?, val target: String)

    companion object {
        /** For [wanted] to show on a phone at [now]; null for the phone's. */
        fun change(wanted: String?, now: String, borrowed: BorrowedNight?): Change {
            // Anything else was chosen on the phone meanwhile.
            val before = borrowed?.takeIf { it.set == now }?.before ?: now
            val target = wanted ?: before
            return Change(BorrowedNight(before, target).takeIf { target != before }, target)
        }
    }
}

/** A profile's [Theme], which is the phone's for the session: Android has no theme per display. */
object PhoneTheme {
    private const val KEY = "theme"
    private const val KEY_BEFORE = "night_before"
    private const val KEY_SET = "night_set"

    fun chosen(context: Context, profile: String): Theme {
        val stored = Profiles.prefsOf(context, profile).getString(KEY, null)
        return Theme.entries.firstOrNull { it.name == stored } ?: Theme.SYSTEM
    }

    /** A session with [profile] shows it. */
    fun choose(context: Context, profile: String, theme: Theme) =
        Profiles.prefsOf(context, profile).edit().putString(KEY, theme.name.takeIf { theme != Theme.SYSTEM }).apply()

    /** Blocks. */
    @Synchronized
    fun show(context: Context, theme: Theme) {
        val prefs = Profiles.global(context)
        val before = prefs.getString(KEY_BEFORE, null)
        val set = prefs.getString(KEY_SET, null)
        val borrowed = if (before != null && set != null) BorrowedNight(before, set) else null
        val wanted = when (theme) {
            Theme.LIGHT -> "no"
            Theme.DARK -> "yes"
            Theme.SYSTEM -> null
        }
        if (wanted == null && borrowed == null) return
        val now = Shell.nightMode() ?: return
        val change = BorrowedNight.change(wanted, now, borrowed)
        // Kept first, in case the app dies between.
        change.keep?.let { keep(context, it) }
        if ((change.target == now || Shell.setNightMode(change.target)) && change.keep == null) keep(context, null)
    }

    /** The phone's theme again. Blocks. */
    fun giveBack(context: Context) = show(context, Theme.SYSTEM)

    private fun keep(context: Context, borrowed: BorrowedNight?) {
        Profiles.global(context).edit().putString(KEY_BEFORE, borrowed?.before).putString(KEY_SET, borrowed?.set).commit()
    }
}
