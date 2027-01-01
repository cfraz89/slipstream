package io.github.cfraz89.slipstream.launcher

import io.github.cfraz89.slipstream.Illustration
import io.github.cfraz89.slipstream.Mark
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
    MOVE(R.string.basic_move), SELECT(R.string.basic_select), BACK(R.string.back), MENU(R.string.basic_menu), MENUS(R.string.basic_menus)
}

/** The [places] on the pad that do a [basic]; [how], where it's not just a press of one, e.g. "Hold". */
data class BasicHint(val basic: Basic, val places: Set<PadPlace>, val how: Wording? = null)

/** The ways a mapping's buttons move the selection. */
enum class NavigationOrientations {
    NONE, VERTICAL, HORIZONTAL, BOTH;

    fun side(dock: Side, landscape: Boolean) = when {
        landscape || this == VERTICAL -> if (dock.vertical) dock else Side.LEFT
        this != NONE && dock.vertical -> Side.BOTTOM
        else -> dock
    }
}

/** What the buttons do in an app in a mode: [labels] on the pad, and [beside] it. */
data class DashMode(
    val id: String,
    val name: Wording,
    val labels: Map<PadPlace, PadLabel>,
    val beside: List<DashButton>,
    val icon: Int,
)

/** [mode], in the app named [app]. */
data class NamedMode(val mode: DashMode, val app: String?)

/** The device's buttons: the app in front uses [modes]' [index], and the dash the rest of this, whatever the app. */
data class DashPad(
    val illustration: Illustration,
    val modes: List<DashMode>,
    val index: Int,
    /** The dash's menus are changed in the menu bar: see [DashNavigation.press]. */
    val layered: Boolean,
    val navigationOrientations: NavigationOrientations,
    /** Null if nothing opens the dash. */
    val opener: PadPress?,
    val basics: List<BasicHint>,
    /** Until the rider has used them. */
    val isNew: Boolean = false,
    /** The [current] mode as the app has it, e.g. "Default - D-pad". */
    val inUse: Wording = modes[index].name,
) {
    val current get() = modes[index]
}
