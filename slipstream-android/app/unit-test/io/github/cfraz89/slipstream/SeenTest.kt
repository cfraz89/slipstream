package io.github.cfraz89.slipstream

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import io.github.cfraz89.slipstream.hidden.ACTIVITY_TYPE_STANDARD
import io.github.cfraz89.slipstream.hidden.RootTaskInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class SeenTest {
    private class Task(app: String, override val visible: Boolean = true, override val topActivityType: Int = ACTIVITY_TYPE_STANDARD) :
        RootTaskInfo {
        override val token = Any()
        override val taskId = 0
        override val displayId = 2
        override val baseIntent = Intent()
        override val baseActivity =ComponentName(app, "$app.Main")
        override val topActivity = baseActivity
        override val bounds = Rect()
        override val isVisible = visible
        override fun getWindowingMode() = 1
    }

    private fun seen(vararg tasks: Task, immersive: Set<String> = emptySet()) = Seen.of(tasks.toList(), immersive)

    @Test
    fun anAppOverHome() {
        val seen = seen(Task(MAPS), Task(APP_ID, visible = false), Task(MUSIC, visible = false))
        assertEquals(Seen(MAPS, covered = true, immersive = false, listOf(MAPS, MUSIC)), seen)
        assertEquals(MAPS, seen.front)
    }

    @Test
    fun homeOverApps() {
        val seen = seen(Task(APP_ID), Task(MAPS, visible = false))
        assertEquals(Seen(APP_ID, covered = false, immersive = false, listOf(MAPS)), seen)
        assertEquals(null, seen.front)
    }

    @Test
    fun coveredWhileTheDisplayWakes() =
        assertEquals(Seen(null, covered = true, immersive = false, listOf(MAPS)), seen(Task(MAPS, visible = false), Task(APP_ID, visible = false)))

    @Test
    fun immersiveByTheTopAppAlone() {
        assertEquals(true, seen(Task(MAPS), immersive = setOf(MAPS)).immersive)
        assertEquals(false, seen(Task(MUSIC), Task(MAPS, visible = false), immersive = setOf(MAPS)).immersive)
    }

    @Test
    fun nothingLeft() = assertEquals(Seen(), seen())

    private companion object {
        const val MAPS = "maps"
        const val MUSIC = "music"
    }
}
