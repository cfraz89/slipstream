package io.github.cfraz89.slipstream.launcher

/** A tip in the overlay, up until the rider does what it says: press [key], where it has one. */
enum class GuideStep(val key: OverlayKey?) {
    MOVE(OverlayKey.DOWN),
    NEXT_MENU(OverlayKey.NEXT_MENU),
    /** Leaves for an app, so what needs none comes before, and what needs one after. */
    GO_IN(OverlayKey.IN),
    REOPEN(null),
    GO_OUT(OverlayKey.OUT),
    /** For a device with only a touchscreen. */
    TOUCH(null),
}

sealed interface GuideEvent {
    data class Pressed(val key: OverlayKey) : GuideEvent

    /** Opened over an app. */
    data object Reopened : GuideEvent
    data object Touched : GuideEvent
}

/** Those a device's buttons can do; null for one with none. */
val OverlayPad?.steps
    get() = if (this == null) listOf(GuideStep.TOUCH) else GuideStep.entries.filter {
        when (it) {
            GuideStep.TOUCH -> false
            GuideStep.REOPEN -> current.opener != null
            else -> it.key in keys
        }
    }

object Guide {
    /** The step after [step], or [step] until [event] does it; null once done. */
    fun after(step: GuideStep, event: GuideEvent, steps: List<GuideStep>): GuideStep? =
        if (does(event, step)) steps.firstOrNull { it > step } else step

    private fun does(event: GuideEvent, step: GuideStep) = when (step) {
        GuideStep.MOVE -> event == GuideEvent.Pressed(OverlayKey.UP) || event == GuideEvent.Pressed(OverlayKey.DOWN)
        GuideStep.NEXT_MENU -> event == GuideEvent.Pressed(OverlayKey.NEXT_MENU) || event == GuideEvent.Pressed(OverlayKey.PREVIOUS_MENU)
        GuideStep.GO_IN, GuideStep.GO_OUT -> event == GuideEvent.Pressed(step.key!!)
        GuideStep.REOPEN -> event == GuideEvent.Reopened
        GuideStep.TOUCH -> event == GuideEvent.Touched
    }
}
