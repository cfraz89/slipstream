package io.github.cfraz89.slipstream

import android.graphics.Rect
import android.view.SurfaceControl
import io.github.cfraz89.slipstream.hidden.ActivityTaskManager
import io.github.cfraz89.slipstream.hidden.Hidden
import io.github.cfraz89.slipstream.hidden.RootTaskInfo
import io.github.cfraz89.slipstream.hidden.TaskCreationParams
import io.github.cfraz89.slipstream.hidden.WINDOWING_MODE_FULLSCREEN
import io.github.cfraz89.slipstream.hidden.WindowContainerTransaction
import io.github.cfraz89.slipstream.hidden.WindowContainerTransaction.Companion.toTop

/**
 * Gives an app's task part of the display. From Android 17 a virtual device's display takes only full
 * screen tasks, and of those only ones made by the task organizer have bounds. Tasks stay in once there.
 */
class TaskRoom {
    /** Null [bounds] are the display's. */
    private class Made(val root: RootTaskInfo, val leash: SurfaceControl, val bounds: Rect?)

    @Volatile private var made: Made? = null
    private val windows get() = ActivityTaskManager.getService().getWindowOrganizerController()

    private class Inside(task: RootTaskInfo, root: RootTaskInfo, front: Boolean) : RootTaskInfo by task {
        override val bounds = root.bounds
        override val visible = root.visible && front
    }

    /** [roots], top first, with the tasks in the room in its place. */
    fun opened(roots: List<RootTaskInfo>): List<RootTaskInfo> {
        val made = made ?: return roots
        return roots.flatMap { root ->
            if (root.taskId == made.root.taskId) inside(made).mapIndexed { i, task -> Inside(task, root, i == 0) } else listOf(root)
        }
    }

    private fun inside(made: Made): List<RootTaskInfo> =
        windows.getTaskOrganizerController().getChildTasks(made.root.token, null).orEmpty()

    /** Gives [front], the display's front task, [bounds]. Without them, the whole display to all in the room. */
    fun place(front: RootTaskInfo, bounds: Rect?) {
        val last = made?.takeIf { it.root.displayId == front.displayId }
        val room = last ?: if (bounds == null) return else make(front.displayId) ?: return
        resize(room, bounds)
        if (bounds == null || inside(room).any { it.taskId == front.taskId }) return
        windows.applyTransaction(
            WindowContainerTransaction.new().apply {
                reparent(front.token, room.root.token, true)
                toTop(room.root.token)
            },
        )
    }

    private fun resize(room: Made, bounds: Rect?) {
        made = Made(room.root, room.leash, bounds)
        if (room.bounds == bounds) return
        // Left to the organizer, which is the phone's SystemUI and doesn't know of the room.
        SurfaceControl.Transaction().use {
            it.setPosition(room.leash, bounds?.left?.toFloat() ?: 0f, bounds?.top?.toFloat() ?: 0f).apply()
        }
        windows.applyTransaction(WindowContainerTransaction.new().apply { setBounds(room.root.token, bounds ?: Rect()) })
    }

    private fun make(display: Int): Made? {
        val params = Hidden.new<TaskCreationParams.Builder>(TaskCreationParams.BUILDER)
            .setDisplayId(display)
            .setWindowingMode(WINDOWING_MODE_FULLSCREEN)
            .build()
        val task = windows.getTaskOrganizerController().createTask(params) ?: return null
        SurfaceControl.Transaction().use { it.setVisibility(task.getLeash(), true).apply() }
        return Made(task.getTaskInfo(), task.getLeash(), null)
    }
}
