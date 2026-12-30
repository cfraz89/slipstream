package io.github.cfraz89.slipstream

import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.NavigationOrientations

/**
 * Key codes as the core reports them. [mark] is what's printed on its key when it's off the pad, and [unmapped] what it
 * does in a mapping that doesn't say.
 */
enum class Input(val code: Int, val title: String, val mark: Mark, val unmapped: Action = Action.NONE) {
    UP(19, "Up", Mark.Arrow(Offset.Zero, 0f, solid = true)),
    DOWN(20, "Down", Mark.Arrow(Offset.Zero, 180f, solid = true)),
    LEFT(21, "Left", Mark.Arrow(Offset.Zero, 270f, solid = true)),
    RIGHT(22, "Right", Mark.Arrow(Offset.Zero, 90f, solid = true)),
    SELECT(23, "Select", Mark.Words(Offset.Zero, "OK")),
    BACK(4, "Back", Mark.Back),
    HOME(3, "Home", Mark.Home),
    VOICE(231, "Voice", Mark.Voice),
    PREVIOUS_TRACK(88, "Previous track", Mark.Skip(forward = false), Action.PREVIOUS_TRACK),
    NEXT_TRACK(87, "Next track", Mark.Skip(forward = true), Action.NEXT_TRACK);

    companion object {
        /** On a steering wheel or handlebar as often as by the pad, so they don't tell which pad it is. */
        val TRACKS = setOf(PREVIOUS_TRACK, NEXT_TRACK)

        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

enum class ActionGroup(val title: String, val note: String? = null) {
    NAVIGATION("Navigation"),
    ARROWS("Arrows"),
    SLIPSTREAM("Slipstream"),
    MEDIA("Media"),
    SOUND("Volume and calls"),
    /** Android gives these no meaning. */
    APP("App keys", "For apps that let you choose what their buttons do"),
    KEYBOARD("Keyboard"),
    FUNCTION("Function keys"),
    GAMEPAD("Game controller"),
}

/** What a press can do. [key] is the Android key it sends, where it's just that; [detail] what isn't plain from the [title]. */
enum class Action(val title: String, val group: ActionGroup?, val key: Int? = null, val detail: String? = null) {
    PREVIOUS("Previous item", ActionGroup.NAVIGATION, detail = "Steps back through everything on screen"),
    NEXT("Next item", ActionGroup.NAVIGATION, detail = "Steps through everything on screen"),
    SELECT("Select", ActionGroup.NAVIGATION, KeyEvent.KEYCODE_DPAD_CENTER),
    BACK("Back", ActionGroup.NAVIGATION, KeyEvent.KEYCODE_BACK),

    UP("Up", ActionGroup.ARROWS, KeyEvent.KEYCODE_DPAD_UP),
    DOWN("Down", ActionGroup.ARROWS, KeyEvent.KEYCODE_DPAD_DOWN),
    LEFT("Left", ActionGroup.ARROWS, KeyEvent.KEYCODE_DPAD_LEFT),
    RIGHT("Right", ActionGroup.ARROWS, KeyEvent.KEYCODE_DPAD_RIGHT),

    /** Pressed again there, it goes to the next menu. */
    DASH("Dash", ActionGroup.SLIPSTREAM, detail = "Apps, notifications, media and mappings"),
    VOICE("Voice assistant", ActionGroup.SLIPSTREAM, KeyEvent.KEYCODE_VOICE_ASSIST),

    PLAY_PAUSE("Play or pause", ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
    PREVIOUS_TRACK("Previous track", ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_PREVIOUS),
    NEXT_TRACK("Next track", ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_NEXT),
    REWIND("Rewind", ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_REWIND),
    FAST_FORWARD("Fast forward", ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD),
    STOP("Stop", ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_STOP),

    VOLUME_UP("Volume up", ActionGroup.SOUND, KeyEvent.KEYCODE_VOLUME_UP),
    VOLUME_DOWN("Volume down", ActionGroup.SOUND, KeyEvent.KEYCODE_VOLUME_DOWN),
    MUTE("Mute", ActionGroup.SOUND, KeyEvent.KEYCODE_VOLUME_MUTE),
    HEADSET("Headset button", ActionGroup.SOUND, KeyEvent.KEYCODE_HEADSETHOOK, "Answers or ends a call, else plays or pauses"),

    GAMEPAD_1("App key 1", ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_1),
    GAMEPAD_2("App key 2", ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_2),
    GAMEPAD_3("App key 3", ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_3),
    GAMEPAD_4("App key 4", ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_4),
    GAMEPAD_5("App key 5", ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_5),
    GAMEPAD_6("App key 6", ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_6),
    GAMEPAD_7("App key 7", ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_7),
    GAMEPAD_8("App key 8", ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_8),

    ENTER("Enter",ActionGroup.KEYBOARD, KeyEvent.KEYCODE_ENTER),
    SPACE("Space", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_SPACE),
    ESCAPE("Escape", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_ESCAPE),
    PAGE_UP("Page up", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_PAGE_UP),
    PAGE_DOWN("Page down", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_PAGE_DOWN),
    START("Home key", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_MOVE_HOME, "Goes to the start"),
    END("End key", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_MOVE_END, "Goes to the end"),
    PLUS("Plus", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_PLUS),
    MINUS("Minus", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_MINUS),
    ZOOM_IN("Zoom in", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_ZOOM_IN),
    ZOOM_OUT("Zoom out", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_ZOOM_OUT),
    MENU("Menu", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_MENU),
    SEARCH("Search", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_SEARCH),
    CAMERA("Camera", ActionGroup.KEYBOARD, KeyEvent.KEYCODE_CAMERA),

    F1("F1", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F1),
    F2("F2", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F2),
    F3("F3", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F3),
    F4("F4", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F4),
    F5("F5", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F5),
    F6("F6", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F6),
    F7("F7", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F7),
    F8("F8", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F8),
    F9("F9", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F9),
    F10("F10", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F10),
    F11("F11", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F11),
    F12("F12", ActionGroup.FUNCTION, KeyEvent.KEYCODE_F12),

    BUTTON_A("A", ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_A),
    BUTTON_B("B", ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_B),
    BUTTON_X("X", ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_X),
    BUTTON_Y("Y", ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_Y),
    BUTTON_L1("Left shoulder", ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_L1),
    BUTTON_R1("Right shoulder", ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_R1),
    BUTTON_START("Start", ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_START),
    BUTTON_SELECT("Select button", ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_SELECT),

    /** Only in [Controls.dash]. */
    CLOSE_DASH("Hide dash", null),

    NONE("Nothing", null);

    companion object {
        /** Released as HOME. */
        fun saved(name: String) = if (name == "HOME") DASH else entries.firstOrNull { it.name == name }
    }
}

/** What each button does. See [Presses]. */
sealed interface Mapping {
    val id: String
    val name: String
    val actions: Map<Input, Action>
    val doublePress: Map<Input, Action>
    val longPress: Map<Input, Action>

    /** Stepping through items is vertical, as lists are, whatever else it has. */
    val navigationOrientations: NavigationOrientations
        get() {
            val does = actions.values
            val vertical = Action.UP in does || Action.DOWN in does
            val horizontal = Action.LEFT in does || Action.RIGHT in does
            return when {
                Action.PREVIOUS in does || Action.NEXT in does -> NavigationOrientations.VERTICAL
                vertical && horizontal -> NavigationOrientations.BOTH
                vertical -> NavigationOrientations.VERTICAL
                horizontal -> NavigationOrientations.HORIZONTAL
                else -> NavigationOrientations.NONE
            }
        }

    fun action(input: Input) = actions[input] ?: input.unmapped

    fun action(input: Input, gesture: Gesture) = when (gesture) {
        Gesture.PRESS -> action(input)
        Gesture.TWICE -> doublePress[input] ?: Action.NONE
        Gesture.HOLD -> longPress[input] ?: Action.NONE
    }

    fun opensDash(input: Input) = Gesture.entries.any { action(input, it) == Action.DASH }

    /** One a [SwitchgearType] comes with. */
    data class BuiltIn(
        override val id: String,
        override val name: String,
        override val actions: Map<Input, Action>,
        override val doublePress: Map<Input, Action> = emptyMap(),
        override val longPress: Map<Input, Action> = emptyMap(),
    ) : Mapping

    /** The user's, for the [SwitchgearType.id] in [type]; null suits any. */
    data class Custom(
        override val id: String,
        override val name: String,
        override val actions: Map<Input, Action> = emptyMap(),
        override val doublePress: Map<Input, Action> = emptyMap(),
        override val longPress: Map<Input, Action> = emptyMap(),
        val type: String? = null,
    ) : Mapping {
        fun with(input: Input, gesture: Gesture, action: Action): Custom {
            fun Map<Input, Action>.changed() = if (action == Action.NONE) this - input else this + (input to action)
            return when (gesture) {
                Gesture.PRESS -> copy(actions = actions + (input to action))
                Gesture.TWICE -> copy(doublePress = doublePress.changed())
                Gesture.HOLD -> copy(longPress = longPress.changed())
            }
        }
    }

    companion object {
        /** Each input as its nearest Android key. */
        val DPAD = BuiltIn(
            "direct", "D-pad",
            mapOf(
                Input.UP to Action.UP, Input.DOWN to Action.DOWN,
                Input.LEFT to Action.LEFT, Input.RIGHT to Action.RIGHT,
                Input.SELECT to Action.SELECT, Input.BACK to Action.BACK,
                Input.HOME to Action.DASH, Input.VOICE to Action.VOICE,
            ),
            longPress = mapOf(Input.SELECT to Action.DASH),
        )

        /** Up and down step through what's on screen. */
        val NAVIGATION = BuiltIn(
            "step", "Navigation", DPAD.actions + mapOf(Input.UP to Action.PREVIOUS, Input.DOWN to Action.NEXT),
            longPress = DPAD.longPress,
        )
    }
}
