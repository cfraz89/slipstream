package io.github.cfraz89.slipstream.launcher

import io.github.cfraz89.slipstream.PadPlace

/** A tip in the overlay, up until the rider does what it says; [lit] on the drawing of their pad. */
enum class GuideStep(val lit: Set<PadPlace>) {
    MOVE(setOf(PadPlace.UP, PadPlace.DOWN)),
    NEXT_MENU(setOf(PadPlace.MIDDLE)),
    CHANGE_MODE(setOf(PadPlace.MIDDLE)),
    /** Leaves for an app, so what needs none comes before, and what needs one after. */
    GO_IN(setOf(PadPlace.RIGHT)),
    REOPEN(setOf(PadPlace.MIDDLE)),
    GO_OUT(setOf(PadPlace.LEFT)),
    /** For a device with only a touchscreen. */
    TOUCH(emptySet()),
}

sealed interface GuideEvent {
    data class Pressed(val key: OverlayKey) : GuideEvent
    data object ModeChanged : GuideEvent

    /** Opened over an app. */
    data object Reopened : GuideEvent
    data object Touched : GuideEvent
}

/** What the guide needs to know of the device's buttons. */
data class GuidePad(
    val places: Set<PadPlace>,
    /** Holding the middle changes mode. */
    val switches: Boolean,
    /** Opens the overlay, and goes to its next menu, e.g. "Middle"; null if no button does. */
    val opener: String?,
) {
    val steps get() = if (places.isEmpty()) listOf(GuideStep.TOUCH) else GuideStep.entries.filter {
        when (it) {
            GuideStep.TOUCH -> false
            GuideStep.CHANGE_MODE -> switches
            GuideStep.NEXT_MENU, GuideStep.REOPEN -> opener != null
            else -> places.containsAll(it.lit)
        }
    }
}

object Guide {
    /** The step after [step], or [step] until [event] does it; null once done. */
    fun after(step: GuideStep, event: GuideEvent, steps: List<GuideStep>): GuideStep? =
        if (does(event, step)) steps.firstOrNull { it > step } else step

    private fun does(event: GuideEvent, step: GuideStep) = when (step) {
        GuideStep.MOVE -> event == GuideEvent.Pressed(OverlayKey.UP) || event == GuideEvent.Pressed(OverlayKey.DOWN)
        GuideStep.NEXT_MENU -> event == GuideEvent.Pressed(OverlayKey.MIDDLE)
        GuideStep.GO_IN -> event == GuideEvent.Pressed(OverlayKey.IN)
        GuideStep.GO_OUT -> event == GuideEvent.Pressed(OverlayKey.OUT)
        GuideStep.CHANGE_MODE -> event == GuideEvent.ModeChanged
        GuideStep.REOPEN -> event == GuideEvent.Reopened
        GuideStep.TOUCH -> event == GuideEvent.Touched
    }
}
