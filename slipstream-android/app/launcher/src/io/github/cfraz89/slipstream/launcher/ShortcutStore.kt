package io.github.cfraz89.slipstream.launcher

import android.content.ComponentName
import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet

/** Slot index to component. Shrinking the grid hides slots without clearing them. */
object ShortcutStore {

    private fun key(index: Int) = "shortcut_$index"

    /** Keeps the head unit and phone remote in sync. */
    val listeners: MutableSet<() -> Unit> = CopyOnWriteArraySet()

    fun get(context: Context, index: Int): ComponentName? =
        Prefs.get(context).getString(key(index), null)
            ?.let { ComponentName.unflattenFromString(it) }

    fun set(context: Context, index: Int, component: ComponentName) {
        Prefs.get(context).edit().putString(key(index), component.flattenToString()).apply()
        listeners.forEach { it() }
    }

    fun clear(context: Context, index: Int) {
        Prefs.get(context).edit().remove(key(index)).apply()
        listeners.forEach { it() }
    }

    /** In visible slots only. */
    fun pinned(context: Context): Set<ComponentName> {
        val result = mutableSetOf<ComponentName>()
        for (index in 0 until Prefs.slotCount(context)) {
            get(context, index)?.let { result.add(it) }
        }
        return result
    }
}
