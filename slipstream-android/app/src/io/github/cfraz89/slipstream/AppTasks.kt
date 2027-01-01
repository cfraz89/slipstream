package io.github.cfraz89.slipstream

import android.graphics.Rect
import android.os.Build
import android.util.Log
import io.github.cfraz89.slipstream.hidden.ACTIVITY_TYPE_STANDARD
import io.github.cfraz89.slipstream.hidden.ActivityTaskManager
import io.github.cfraz89.slipstream.hidden.RootTaskInfo
import io.github.cfraz89.slipstream.hidden.WINDOWING_MODE_MULTI_WINDOW
import io.github.cfraz89.slipstream.hidden.WINDOWING_MODE_UNDEFINED
import io.github.cfraz89.slipstream.hidden.WindowContainerTransaction
import java.util.concurrent.Executor

/** How a task is laid out: its density and place, or the display's. */
data class TaskShape(val density: Int = DISPLAYS, val bounds: Rect? = null) {
    companion object {
        /** DENSITY_DPI_UNDEFINED. */
        const val DISPLAYS = 0
    }
}

/** [apps] hide the system bars, and have [bounds] in front of [home]. */
data class ImmersiveApps(val apps: Set<String>, val bounds: Rect, val home: String)

/**
 * Gives apps shapes of their own on the display, [displayId] while there is one. One that moves
 * to the phone, between sessions too, goes back to the phone's. In the shell server, on [worker].
 */
class AppTasks(private val worker: Executor, private val displayId: () -> Int?) {
    private val room = if (Build.VERSION.SDK_INT > Build.VERSION_CODES.BAKLAVA) TaskRoom() else null

    /** [display]'s apps' tasks, top first, whether or not in the [room]. */
    fun on(display: Int): List<RootTaskInfo> = roots(display).let { room?.opened(it) ?: it }

    private fun roots(display: Int) = ActivityTaskManager.getService().getAllRootTaskInfosOnDisplay(display)

    /** [token] is a WindowContainerToken, kept to reach the task once it's off the display. */
    private class Given(val token: Any, val shape: TaskShape)

    private var densities = emptyMap<String, Int>()
    private var immersive: ImmersiveApps? = null
    /** By task. */
    private val given = HashMap<Int, Given>()
    private var watch: TaskWatch? = null

    /** In place of the last, by package. */
    fun setDensities(densities: Map<String, Int>) = worker.execute {
        this.densities = densities
        look()
    }

    /** In place of the last. On [worker]. */
    fun setImmersive(immersive: ImmersiveApps?) {
        if (immersive == this.immersive) return
        this.immersive = immersive
        look()
    }

    private fun look() {
        val watching = watch
        when {
            watching != null -> watching.look()
            densities.isNotEmpty() || immersive != null -> watch = TaskWatch(worker, ::apply).also { it.start() }
        }
    }

    private fun apply() {
        try {
            fun roots() = displayId()?.let(::roots).orEmpty().filter { it.topActivityType == ACTIVITY_TYPE_STANDARD }
            val roots = roots()
            val tasks = room?.opened(roots) ?: roots
            val wanted = shapes(tasks.map { it.taskId to it.baseActivity?.packageName }, densities, immersive)
            val front = tasks.firstOrNull()
            val beside = front?.let { wanted[it.taskId]?.bounds }
            if (front != null) room?.place(front, beside)
            val shapes = if (room == null) wanted else wanted.mapValues { it.value.copy(bounds = null) }
            val changes = changes(shapes, given.mapValues { it.value.shape })
            val tokens = changes.keys.associateWith { id -> tasks.find { it.taskId == id }?.token ?: given.getValue(id).token }
            val wct = WindowContainerTransaction.new()
            for ((task, shape) in changes) wct.reshape(tokens.getValue(task), given[task]?.shape ?: TaskShape(), shape)
            // Again, as the front task may have gone into the room.
            val placed = if (beside == null) emptyList() else roots()
            val behindHome = behindHome(placed.map { it.baseActivity?.flattenToString() }, immersive?.home)
            for (i in behindHome) wct.reorder(placed[i].token, false)
            if (changes.isNotEmpty() || behindHome.isNotEmpty()) {
                ActivityTaskManager.getService().getWindowOrganizerController().applyTransaction(wct)
            }
            for ((task, shape) in changes) {
                if (shape == TaskShape()) given -= task else given[task] = Given(tokens.getValue(task), shape)
            }
            if (densities.isEmpty() && immersive == null && given.isEmpty()) {
                watch?.stop()
                watch = null
            }
        } catch (e: RuntimeException) {
            Log.w("slipstream", "Couldn't shape the display's apps", e)
        }
    }

    private fun WindowContainerTransaction.reshape(task: Any, from: TaskShape, to: TaskShape) {
        if (to.density != from.density) setDensityDpi(task, to.density)
        if (to.bounds == from.bounds) return
        // Full screen ignores bounds.
        setWindowingMode(task, if (to.bounds == null) WINDOWING_MODE_UNDEFINED else WINDOWING_MODE_MULTI_WINDOW)
        setBounds(task, to.bounds ?: Rect())
    }

    companion object {
        /** Each of [tasks]', top first with their apps. Only the front one has an immersive app's bounds. */
        fun shapes(tasks: List<Pair<Int, String?>>, densities: Map<String, Int>, immersive: ImmersiveApps?): Map<Int, TaskShape> =
            tasks.mapIndexed { i, (task, app) ->
                task to TaskShape(densities[app] ?: TaskShape.DISPLAYS, immersive?.bounds?.takeIf { i == 0 && app in immersive.apps })
            }.toMap()

        /**
         * Which of [tasks], top first, to send to the back in turn for [home] to be right behind the front
         * one. Android runs whatever is behind a task that doesn't fill the display, down to one that does.
         */
        fun behindHome(tasks: List<String?>, home: String?): List<Int> {
            val at = tasks.indexOf(home)
            return if (at < 2) emptyList() else tasks.indices.filter { it != 0 && it != at }
        }

        /** Each task's shape to set, from the ones [wanted] and [given]. */
        fun changes(wanted: Map<Int, TaskShape>, given: Map<Int, TaskShape>): Map<Int, TaskShape> =
            (wanted.keys + given.keys).associateWith { wanted[it] ?: TaskShape() }.filter { (task, shape) -> shape != (given[task] ?: TaskShape()) }
    }
}
