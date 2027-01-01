package io.github.cfraz89.slipstream.launcher

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import io.github.cfraz89.slipstream.Illustration
import io.github.cfraz89.slipstream.Mark
import io.github.cfraz89.slipstream.ModeGlyph
import io.github.cfraz89.slipstream.PadLabel
import io.github.cfraz89.slipstream.PadPlace
import io.github.cfraz89.slipstream.Wording

enum class Gesture { PRESS, TWICE, HOLD }

/** A way to press something, e.g. "Hold middle"; [place] is null off the pad. */
data class PadPress(val title: Wording, val place: PadPlace?, val gesture: Gesture = Gesture.PRESS)

/** A button off the pad, printed with [mark], and what it does. */
data class DashButton(val title: Int, val mark: Mark, val label: PadLabel)

/** What it takes to use the dash. */
enum class Basic(val title: Int) {
    MOVE(R.string.basic_move), SELECT(R.string.basic_select), BACK(R.string.back), MENUS(R.string.basic_menus)
}

/** The [places] on the pad that do a [basic]; [how], where it's not just a press of one, e.g. "Twice". */
data class BasicHint(val basic: Basic, val places: Set<PadPlace>, val how: Wording? = null)

/** The ways a mapping's buttons move the selection. */
enum class NavigationOrientations {
    NONE, VERTICAL, HORIZONTAL, BOTH;

    /** The dash's menu bar runs the way they change menu, else along [screen]. */
    fun side(screen: Side) = when (this) {
        VERTICAL -> if (screen.vertical) screen else Side.LEFT
        HORIZONTAL, BOTH -> if (screen.vertical) Side.BOTTOM else screen
        NONE -> screen
    }
}

/** What the buttons do in a mode:[labels] on the pad, and [beside] it. */
data class DashMode(
    val id: String,
    val name: Wording,
    val labels: Map<PadPlace, PadLabel>,
    val beside: List<DashButton>,
    /** Those that move the selection. */
    val moves: Set<PadPlace>,
    /** Through items, rather than as arrows. */
    val steps: Boolean,
    /** The dash's menus are changed in the menu bar, where it opens: see [DashNavigation.start]. */
    val layered: Boolean,
    val navigationOrientations: NavigationOrientations,
    /** Null if nothing opens the dash. */
    val opener: PadPress?,
    val basics: List<BasicHint>,
)

@Composable
fun ModeGlyph(mode: DashMode, color: Color, modifier: Modifier = Modifier) =
    ModeGlyph(mode.labels.keys, mode.moves, mode.steps, color, modifier)

/** The device's buttons: in use is [modes]' [index], which [isNew] to the rider until they've used it. */
data class DashPad(val illustration: Illustration, val modes: List<DashMode>, val index: Int, val isNew: Boolean = false) {
    val current get() = modes[index]
}
