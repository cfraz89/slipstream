package io.github.cfraz89.slipstream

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
        // What opens it goes round the menus, and held closes it; else left and right do, and it closes.
        val cycles = opensFromMiddle || when (layout) {
            is SwitchgearLayout.Dial -> true
            is SwitchgearLayout.FourWay -> PadPlace.LEFT !in layout.pad || PadPlace.RIGHT !in layout.pad
        }
        val opener = if (cycles) Action.DASH else Action.CLOSE_DASH
        val (left, right) = when (layout) {
            is SwitchgearLayout.Dial -> Action.UP to Action.DOWN
            is SwitchgearLayout.FourWay -> if (cycles) Action.BACK to Action.SELECT else Action.LEFT to Action.RIGHT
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
                action == Action.DASH -> opener
                action.group == ActionGroup.MEDIA || action.group == ActionGroup.SOUND -> action
                else -> Mapping.DPAD.action(it)
            }
        }
        fun Map<Input, Action>.dash() = filterValues { it == Action.DASH }
        val presses = pad + beside
        val twice = mode.doublePress.dash().mapValues { opener }
        val otherMenus = !cycles || Action.BACK in presses.values || Action.DASH in presses.values + twice.values
        val held = (mode.longPress.dash() + presses.dash()).mapValues { if (otherMenus) Action.CLOSE_DASH else Action.DASH }
        return Mapping.BuiltIn("dash", "Dash", presses, twice, held)
    }

    /**
     * What does [action] in [mapping], by a press, else a double press, else a hold; null if nothing does.
     * The pad's come first: devices declare buttons they don't have, but not a pad.
     */
    fun press(mapping: Mapping, action: Action): PadPress? {
        val ways = Gesture.entries.flatMap { gesture ->
            layout.inputs.filter { mapping.action(it, gesture) == action }.map { PadPress(title(it, gesture), layout.place(it), gesture) }
        }
        return ways.firstOrNull { it.place != null } ?: ways.firstOrNull()
    }

    private fun title(input: Input, gesture: Gesture): String {
        val name = type.title(input)
        return when (gesture) {
            Gesture.PRESS -> name
            Gesture.TWICE -> "$name twice"
            Gesture.HOLD -> if (layout is SwitchgearLayout.Dial && layout.place(input) != null) "$name and hold" else "Hold ${name.lowercase()}"
        }
    }

    /** Those that move the selection in [mode]. */
    fun moves(mode: Mapping) = layout.pad.filterValues { mode.action(it) in MOVES }.keys

    /** What opens the dash in [mode]. */
    fun opener(mode: Mapping) = press(mode, Action.DASH)

    /** What [mode] does by place, as the drawing has it. */
    fun labels(mode: Mapping): Map<PadPlace, PadLabel> = layout.pad.mapValues { (_, input) -> label(mode, input) }

    fun label(mode: Mapping, input: Input): PadLabel {
        val inDash = dash(mode)
        fun title(gesture: Gesture): String {
            val action = mode.action(input, gesture)
            return if (action != Action.DASH) action.title else when (inDash.action(input, gesture)) {
                Action.DASH -> "Open/cycle dash"
                else -> "Open/hide dash"
            }
        }
        // Not the mode's, but what holding it does once it has opened the dash.
        val hides = Action.CLOSE_DASH.title.takeIf { mode.action(input) == Action.DASH && inDash.longPress[input] == Action.CLOSE_DASH }
        val held = if (input in mode.longPress) title(Gesture.HOLD) else hides
        return PadLabel(
            title(Gesture.PRESS),
            listOfNotNull("Twice: ${title(Gesture.TWICE)}".takeIf { input in mode.doublePress }, held?.let { "Hold: $it" }),
        )
    }

    private companion object {
        val MOVES = setOf(Action.PREVIOUS, Action.NEXT, Action.UP, Action.DOWN, Action.LEFT, Action.RIGHT)
    }
}
