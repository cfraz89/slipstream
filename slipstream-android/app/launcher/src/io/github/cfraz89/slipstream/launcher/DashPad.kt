package io.github.cfraz89.slipstream.launcher

import io.github.cfraz89.slipstream.Illustration
import io.github.cfraz89.slipstream.Mark
import io.github.cfraz89.slipstream.PadLabel
import io.github.cfraz89.slipstream.PadPlace

enum class Gesture { PRESS, TWICE, HOLD }

/** A way to press something, e.g. "Hold middle"; [place] is null off the pad. */
data class PadPress(val title: String, val place: PadPlace?, val gesture: Gesture = Gesture.PRESS)

/** A button off the pad, printed with [mark], and what it does. */
data class DashButton(val title: String, val mark: Mark, val label: PadLabel)

/** What the buttons do in a mode: [labels] on the pad, and [beside] it. */
data class DashMode(
    val id: String,
    val name: String,
    val labels: Map<PadPlace, PadLabel>,
    val beside: List<DashButton>,
    /** Those that move the selection, which tells modes apart at a glance. */
    val moves: Set<PadPlace>,
    /** Null if nothing opens the dash. */
    val opener: PadPress?,
)

/** The device's buttons: in use is [modes]' [index], whose presses in the dash are [keys]. */
data class DashPad(val illustration: Illustration, val modes: List<DashMode>, val index: Int, val keys: Map<DashKey, PadPress>) {
    val current get() = modes[index]

    /** The one after [current]. */
    val other get() = modes[(index + 1) % modes.size]
}
