package io.github.cfraz89.slipstream.launcher

import androidx.annotation.DrawableRes
import io.github.cfraz89.slipstream.Illustration
import io.github.cfraz89.slipstream.PadLabel
import io.github.cfraz89.slipstream.PadPlace

enum class Gesture { PRESS, TWICE, HOLD }

/** A way to press something, e.g. "Hold middle"; [place] is null off the pad. */
data class PadPress(val title: String, val place: PadPlace?, val gesture: Gesture = Gesture.PRESS)

/** A button off the pad, shown by its [icon] where it has one, and what it does. */
data class OverlayButton(val title: String, @param:DrawableRes val icon: Int?, val label: PadLabel)

/** What the buttons do in a mode: [labels] on the pad, and [beside] it. */
data class OverlayMode(
    val id: String,
    val name: String,
    val labels: Map<PadPlace, PadLabel>,
    val beside: List<OverlayButton>,
    /** Those that move the selection, which tells modes apart at a glance. */
    val moves: Set<PadPlace>,
    /** Null if nothing opens the overlay. */
    val opener: PadPress?,
)

/** The device's buttons: in use is [modes]' [index], whose presses in the overlay are [keys]. */
data class OverlayPad(val illustration: Illustration,val modes: List<OverlayMode>, val index: Int, val keys: Map<OverlayKey, PadPress>) {
    val current get() = modes[index]

    /** The one after [current]. */
    val other get() = modes[(index + 1) % modes.size]
}
