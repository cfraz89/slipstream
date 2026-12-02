package io.github.cfraz89.slipstream.launcher

import android.content.ComponentName
import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Slot index -> component. Slots are addressed by grid position, so changing the
 * grid dimensions keeps whatever still fits and leaves the rest stored but unshown.
 */
object ShortcutStore {

    private fun key(index: Int) = "shortcut_$index"

    /** Told of every change, so the head unit and the phone remote stay in step. */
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

    /** Components currently pinned to a visible slot. */
    fun pinned(context: Context): Set<ComponentName> {
        val result = mutableSetOf<ComponentName>()
        for (index in 0 until Prefs.slotCount(context)) {
            get(context, index)?.let { result.add(it) }
        }
        return result
    }
}
