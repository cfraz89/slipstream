package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.hidden.RootTaskInfo

/** An app's power saving screen, as Google Maps has while navigating: a task Android opens on the phone as its screen turns off. */
object MinMode {
    private const val START = "com.android.systemui.action.START_MINMODE"

    fun has(task: RootTaskInfo) = task.baseIntent.action == START

    /** The [device]'s tasks that closing the [phone]'s front power saving screen opens there; both top first. */
    fun atRisk(phone: List<RootTaskInfo>, device: List<RootTaskInfo>): Set<Int> {
        val app = phone.firstOrNull()?.takeIf(::has)?.baseActivity?.packageName ?: return emptySet()
        return device.filter { it.baseActivity?.packageName == app && !has(it) }.map { it.taskId }.toSet()
    }
}
