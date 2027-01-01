package io.github.cfraz89.slipstream.launcher

import android.content.ComponentName
import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet

/** Home's shortcuts in order, stored a slot each from the first. */
object ShortcutStore {

    /** Stored slots read back; more than any screen shows. */
    private const val MAX = 48
    private const val CHOSEN = "shortcuts_chosen"

    private fun key(index: Int) = "shortcut_$index"

    /** Told of each change. */
    val listeners: MutableSet<() -> Unit> = CopyOnWriteArraySet()

    private fun get(context: Context, index: Int): ComponentName? =
        Prefs.get(context).getString(key(index), null)
            ?.let { ComponentName.unflattenFromString(it) }

    /** Skips unset slots, and repeats of an app. */
    fun all(context: Context): List<ComponentName> =
        (0 until MAX).mapNotNull { get(context, it) }.distinct()

    /** Whether they've been set, to none too. */
    fun chosen(context: Context) = Prefs.get(context).getBoolean(CHOSEN, false) || all(context).isNotEmpty()

    /** [shortcuts] where none have been [chosen]. */
    @Synchronized
    fun suggest(context: Context, shortcuts: List<ComponentName>) {
        if (shortcuts.isNotEmpty() && !chosen(context)) setAll(context, shortcuts)
    }

    @Synchronized
    fun setAll(context: Context, shortcuts: List<ComponentName>) {
        val edit = Prefs.get(context).edit().putBoolean(CHOSEN, true)
        for (index in 0 until MAX) {
            val component = shortcuts.getOrNull(index)
            if (component != null) edit.putString(key(index), component.flattenToString()) else edit.remove(key(index))
        }
        edit.apply()
        listeners.forEach { it() }
    }
}
