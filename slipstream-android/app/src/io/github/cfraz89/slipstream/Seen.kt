package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.hidden.ACTIVITY_TYPE_STANDARD
import io.github.cfraz89.slipstream.hidden.RootTaskInfo

/**
 * What's on the device's display: [top] is the package showing, [covered] with an app over home,
 * [immersive] where [top] hides the system bars; [recent] the apps, top first.
 */
data class Seen(
    val top: String? = null,
    val covered: Boolean = false,
    val immersive: Boolean = false,
    val recent: List<String> = emptyList(),
) {
    /** The app over the wallpaper. */
    val front get() = recent.firstOrNull().takeIf { covered }

    companion object {
        /** From the display's [tasks], top first, and the packages [immersive]. */
        fun of(tasks: List<RootTaskInfo>, immersive: Set<String>): Seen {
            val top = tasks.filter { it.visible }.firstNotNullOfOrNull { it.topActivity?.packageName }
            // By order alone, as none is visible while the display wakes.
            val apps = tasks.filter { it.topActivityType == ACTIVITY_TYPE_STANDARD }.map { it.baseActivity?.packageName }
            val covered = apps.firstOrNull().let { it != null && it != APP_ID }
            return Seen(top, covered, top in immersive, apps.filterNotNull().filter { it != APP_ID }.distinct())
        }
    }
}
