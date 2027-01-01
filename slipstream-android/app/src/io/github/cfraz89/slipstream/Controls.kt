package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.Basic
import io.github.cfraz89.slipstream.launcher.BasicHint
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.PadPress

/** A device's switchgear and its mappings, never empty: [modes], as only one is in use at a time. */
data class Controls(val type: SwitchgearType, val modes: List<Mapping>) {
    val layout get() = type.layout

    fun mode(id: String?) = modes.firstOrNull { it.id == id } ?: modes.first()

    fun after(mode: Mapping) = modes[(modes.indexOfFirst { it.id == mode.id } + 1) % modes.size]

    /** The dash's while in [mode], by place on the pad. */
    fun dash(mode: Mapping): Mapping {
        val opensFromMiddle = layout.pad[PadPlace.MIDDLE]?.let(mode::action) == Action.DASH
        val layered = opensFromMiddle || steps(mode) || when (layout) {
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
        return Mapping.BuiltIn("dash", R.string.dash,presses + presses.dash(), mode.doublePress.dashOrBack(), mode.longPress.dashOrBack())
    }

    /**
     * What does [action] in [mapping], by a press, else a double press, else a hold; null if nothing does.
     * The pad's come first: devices declare buttons they don't have, but not a pad.
     */
    fun press(mapping: Mapping, action: Action): PadPress? {
        val ways = Gesture.entries.flatMap { gesture ->
            layout.inputs.filter { gesture in type.gestures(it) && mapping.action(it, gesture) == action }.map { PadPress(title(it, gesture), layout.place(it), gesture) }
        }
        return ways.firstOrNull { it.place != null } ?: ways.firstOrNull()
    }

    private fun title(input: Input, gesture: Gesture): Wording {
        val name = wording(type.title(input))
        return when (gesture) {
            Gesture.PRESS -> name
            Gesture.TWICE -> wording(R.string.gesture_twice, name)
            Gesture.HOLD ->
                if (layout is SwitchgearLayout.Dial && layout.place(input) != null) wording(R.string.gesture_and_hold, name)
                else wording(R.string.gesture_hold, Wording.Lowercase(name))
        }
    }

    /** Those that move the selection in [mode]: by steps, where it has them, else as arrows. */
    fun moves(mode: Mapping) = doing(mode, STEPS).ifEmpty { doing(mode, ARROWS) }

    /** Whether [mode] steps through what's on screen. */
    fun steps(mode: Mapping) = doing(mode, STEPS).isNotEmpty()

    private fun doing(mode: Mapping, actions: Set<Action>) = layout.pad.filterValues { mode.action(it) in actions }.keys

    /** What opens the dash in [mode]. */
    fun opener(mode: Mapping) = press(mode, Action.DASH)

    /** How to use the dash in [mode]. */
    fun basics(mode: Mapping): List<BasicHint> {
        val dash = dash(mode)
        fun pressing(basic: Basic, vararg actions: Action) =
            doing(dash, actions.toSet()).ifEmpty { null }?.let { BasicHint(basic, it) }
        fun by(basic: Basic, action: Action) = press(dash, action)?.let {
            val how = when {
                it.place == null -> it.title
                it.gesture == Gesture.TWICE -> wording(R.string.twice)
                it.gesture == Gesture.HOLD -> wording(R.string.hold)
                else -> null
            }
            BasicHint(basic, setOfNotNull(it.place), how)
        }
        return listOfNotNull(
            pressing(Basic.MOVE, Action.UP, Action.DOWN),
            by(Basic.SELECT, Action.SELECT),
            pressing(Basic.MENUS, Action.LEFT, Action.RIGHT) ?: by(Basic.BACK, Action.BACK)?.takeUnless { it.how == wording(Input.BACK.title) },
        )
    }

    /** Whether the dash's in [mode] has no left and right to change menu from anywhere. */
    fun layered(mode: Mapping) = doing(dash(mode), setOf(Action.LEFT, Action.RIGHT)).isEmpty()

    /** What [mode] does by place, as the drawing has it. */
    fun labels(mode: Mapping): Map<PadPlace, PadLabel> = layout.pad.mapValues { (_, input) -> label(mode, input) }

    fun label(mode: Mapping, input: Input): PadLabel {
        val inDash = dash(mode)
        fun title(gesture: Gesture): Wording {
            val action = mode.action(input, gesture)
            return if (action != Action.DASH) action.title else when (inDash.action(input, gesture)) {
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
        val ARROWS = setOf(Action.UP, Action.DOWN, Action.LEFT, Action.RIGHT)
    }
}
