package io.github.cfraz89.slipstream

/** How an app comes to the front of the display. */
enum class Opening {
    RAISE, LAUNCH, STARTING;

    companion object {
        /** A task already on the display is raised; one launched within [gapMs] is still starting. */
        fun of(onDisplay: Boolean, launchedAt: Long?, now: Long, gapMs: Long) = when {
            onDisplay -> RAISE
            launchedAt != null && now - launchedAt < gapMs -> STARTING
            else -> LAUNCH
        }
    }
}
