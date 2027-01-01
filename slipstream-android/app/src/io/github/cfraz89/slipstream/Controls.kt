package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.Basic
import io.github.cfraz89.slipstream.launcher.BasicHint
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.PadPress
import io.github.cfraz89.slipstream.launcher.R as LauncherR
import io.github.cfraz89.slipstream.ui.R as UiR

/**
 * A device's switchgear and its [mappings] as saved, never empty. [chosen] is what the user has opening the
 * dash, if its type still allows it. [sideMenus]: the dash's menu bar is at the side; left is back to it, right in.
 */
data class Controls(
    val type: SwitchgearType, val mappings: List<Mapping>, private val chosen: ButtonPress? = null, val sideMenus: Boolean = false,
) {
    val layout get() = type.layout

    /** What opens the dash from everywhere, besides a Home button; null where nothing could. */
    val dashPress = chosen?.takeIf { it in type.dashChoices } ?: type.dashDefault

    /** All that opens the dash, which no mapping can use. */
    val dashPresses = setOfNotNull(dashPress, ButtonPress(Input.HOME, Gesture.PRESS).takeIf { Input.HOME in layout.inputs })

    /** The [mappings] as they work, around [dashPresses]. Only one is in use at a time. */
    val modes = mappings.map { it.around(dashPresses, type) }

    /** For the dash, and apps not given another. */
    val default get() = modes.first()

    /** With only the mappings [app] can use, or the default can for null. */
    fun within(app: String?): Controls {
        val first = mappings.first()
        val usable = mappings.filter { it == first || it !is Mapping.Custom || it.place == null || it.place.app == app }
        return if (usable.size == mappings.size) this else copy(mappings = usable)
    }

    /** The one made for [app] alone, or for the default for null. */
    fun own(app: String?) = mappings.filterIsInstance<Mapping.Custom>().firstOrNull { it.place != null && it.place.app == app }

    fun mode(id: String?) = modes.firstOrNull { it.id == id } ?: default

    /** The [modes] to choose from, in the same order whatever the default: the type's, then the user's, an app's last. */
    val listed get() = modes.sortedWith(
        compareBy({ it is Mapping.Custom }, { mode -> type.mappings.indexOfFirst { it.id == mode.id } }, { (it as? Mapping.Custom)?.place?.app != null }),
    )

    /** [mode]'s among the [listed], where an app's custom buttons may be beside the default's. */
    fun title(mode: Mapping): Wording {
        val defaults = (mode as? Mapping.Custom)?.place?.let { it.app == null } == true
        return if (defaults && mappings.any { (it as? Mapping.Custom)?.place?.app != null }) wording(LauncherR.string.default_value, mode.title)
        else mode.title
    }

    fun after(mode: Mapping) = listed.run { get((indexOfFirst { it.id == mode.id } + 1) % size) }

    /** The dash's, by place on the pad: the [default]'s way, whatever app it's over. */
    val dash: Mapping by lazy {
        val mode = default
        val opensFromMiddle = layout.pad[PadPlace.MIDDLE]?.let(mode::action) == Action.DASH
        val layered = sideMenus || opensFromMiddle || steps(mode) || when (layout) {
            is SwitchgearLayout.Dial -> true
            is SwitchgearLayout.FourWay -> PadPlace.LEFT !in layout.pad || PadPlace.RIGHT !in layout.pad
        }
        val (left, right) = when (layout) {
            is SwitchgearLayout.Dial -> Action.UP to Action.DOWN
            is SwitchgearLayout.FourWay -> if (layered) Action.BACK to Action.SELECT else Action.LEFT to Action.RIGHT
        }
        val pad = layout.pad.entries.associate { (place, input) ->
            input to when (place) {
                PadPlace.UP -> Action.UP
                PadPlace.DOWN -> Action.DOWN
                PadPlace.LEFT -> left
                PadPlace.RIGHT -> right
                PadPlace.MIDDLE -> if (opensFromMiddle) Action.DASH else Action.SELECT
            }
        }
        val beside = layout.beside.associateWith {
            val action = mode.action(it)
            when {
                action == Action.DASH || action.group == ActionGroup.MEDIA || action.group == ActionGroup.SOUND -> action
                else -> Mapping.DPAD.action(it)
            }
        }
        val presses = pad + beside
        // Something always leads back to the menu bar.
        val opener = if (layered && Action.BACK !in presses.values) Action.BACK else Action.CLOSE_DASH
        fun Map<Input, Action>.dash() = filterValues { it == Action.DASH }.mapValues { opener }
        fun Map<Input, Action>.dashOrBack() = filterValues { it == Action.BACK } + dash()
        Mapping.BuiltIn("dash", R.string.dash, presses + presses.dash(), mode.doublePress.dashOrBack(), mode.longPress.dashOrBack())
    }

    /**
     * What does [action] in [mapping], by a press, else a double press, else a hold; null if nothing does.
     * The pad's come first: devices declare buttons they don't have, but not a pad.
     */
    fun press(mapping: Mapping, action: Action): PadPress? {
        val ways = Gesture.entries.flatMap { gesture ->
            layout.inputs.filter { gesture in type.gestures(it) && mapping.action(it, gesture) == action }.map { pad(ButtonPress(it, gesture)) }
        }
        return ways.firstOrNull { it.place != null } ?: ways.firstOrNull()
    }

    private fun pad(press: ButtonPress) = PadPress(title(press), layout.place(press.input), press.gesture)

    fun title(press: ButtonPress) = title(press.input, press.gesture)

    private fun title(input: Input, gesture: Gesture): Wording {
        val name = wording(type.title(input))
        return when (gesture) {
            Gesture.PRESS -> name
            Gesture.TWICE -> when {
                layout !is SwitchgearLayout.Dial || layout.place(input) == null -> wording(R.string.gesture_double, Wording.Lowercase(name))
                layout.place(input) == PadPlace.MIDDLE -> wording(R.string.double_press)
                else -> wording(R.string.gesture_twice, name)
            }
            Gesture.HOLD ->
                if (layout is SwitchgearLayout.Dial && layout.place(input) != null) wording(R.string.gesture_and_hold, name)
                else wording(R.string.gesture_hold, Wording.Lowercase(name))
        }
    }

    /** Whether [mode] steps through what's on screen. */
    private fun steps(mode: Mapping) = doing(mode, STEPS).isNotEmpty()

    fun icon(mode: Mapping) = when {
        mode is Mapping.Custom -> UiR.drawable.ic_sl_mode_custom
        steps(mode) -> UiR.drawable.ic_sl_mode_navigation
        else -> UiR.drawable.ic_sl_mode_dpad
    }

    private fun doing(mode: Mapping, actions: Set<Action>) = layout.pad.filterValues { mode.action(it) in actions }.keys

    /** What to tell the user opens the dash. */
    val opener get() = (dashPress ?: dashPresses.firstOrNull())?.let(::pad)

    /** How to use the dash. */
    fun basics(): List<BasicHint> {
        fun pressing(basic: Basic, vararg actions: Action) =
            doing(dash, actions.toSet()).ifEmpty { null }?.let { BasicHint(basic, it) }
        fun by(basic: Basic, action: Action) = press(dash, action)?.let {
            val how = when {
                it.place == null -> it.title
                it.gesture == Gesture.TWICE -> wording(R.string.times_two)
                it.gesture == Gesture.HOLD -> wording(R.string.hold)
                else -> null
            }
            BasicHint(basic, setOfNotNull(it.place), how)
        }
        return listOfNotNull(
            pressing(Basic.MOVE, Action.UP, Action.DOWN),
            pressing(Basic.SELECT, Action.SELECT) ?: by(Basic.SELECT, Action.SELECT),
            // A Back button says so itself.
            by(if (leftIsBack) Basic.MENU else Basic.BACK, Action.BACK)?.takeUnless { it.how == wording(Input.BACK.title) },
            pressing(Basic.MENUS, Action.LEFT, Action.RIGHT),
        )
    }

    /** Whether what's Left in apps is Back in the [dash]. */
    private val leftIsBack get() = layout.pad[PadPlace.LEFT]?.let { default.action(it) == Action.LEFT && dash.action(it) == Action.BACK } == true

    /** The ways the [dash] moves where its bar could run either way. */
    val navigationOrientations get() = (if (sideMenus) copy(sideMenus = false) else this).dash.navigationOrientations

    /** Whether the [dash] has no left and right to change menu from anywhere. */
    val layered get() = doing(dash, setOf(Action.LEFT, Action.RIGHT)).isEmpty()

    /** What [mode] does by place, as the drawing has it. */
    fun labels(mode: Mapping): Map<PadPlace, PadLabel> = layout.pad.mapValues { (_, input) -> label(mode, input) }

    fun label(mode: Mapping, input: Input): PadLabel {
        fun title(gesture: Gesture): Wording {
            val action = mode.action(input, gesture)
            return if (action != Action.DASH) action.title else when (dash.action(input, gesture)) {
                Action.BACK -> wording(R.string.open_dash_or_back)
                else -> wording(R.string.open_or_hide_dash)
            }
        }
        return PadLabel(
            title(Gesture.PRESS),
            listOfNotNull(
                wording(R.string.twice_does, title(Gesture.TWICE)).takeIf { input in mode.doublePress },
                wording(R.string.hold_does, title(Gesture.HOLD)).takeIf { input in mode.longPress && type.canHold(input) },
            ),
        )
    }

    private companion object {
        val STEPS = setOf(Action.PREVIOUS, Action.NEXT)
    }
}
