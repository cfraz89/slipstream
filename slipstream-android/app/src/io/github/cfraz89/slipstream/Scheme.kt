package io.github.cfraz89.slipstream

import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.NavigationOrientations

/**
 * Key codes as the core reports them. [mark] is what's printed on its key when it's off the pad, and [unmapped] what it
 * does in a scheme that doesn't say.
 */
enum class Input(val code: Int, @StringRes val title: Int, val mark: Mark, val unmapped: Action = Action.NONE) {
    UP(19, R.string.up, Mark.Arrow(Offset.Zero, 0f, solid = true)),
    DOWN(20, R.string.down, Mark.Arrow(Offset.Zero, 180f, solid = true)),
    LEFT(21, R.string.left, Mark.Arrow(Offset.Zero, 270f, solid = true)),
    RIGHT(22, R.string.right, Mark.Arrow(Offset.Zero, 90f, solid = true)),
    SELECT(23, R.string.basic_select, Mark.Words(Offset.Zero, "OK")),
    BACK(4, R.string.back, Mark.Back),
    /** Always opens the dash: see [Controls.dashPresses]. */
    HOME(3, R.string.home, Mark.Home, Action.DASH),
    VOICE(231, R.string.voice, Mark.Voice),
    PREVIOUS_TRACK(88, R.string.playing_previous, Mark.Skip(forward = false), Action.PREVIOUS_TRACK),
    NEXT_TRACK(87, R.string.playing_next, Mark.Skip(forward = true), Action.NEXT_TRACK);

    companion object {
        /** On a steering wheel or handlebar as often as by the pad, so they don't tell which pad it is. */
        val TRACKS = setOf(PREVIOUS_TRACK, NEXT_TRACK)

        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

enum class ActionGroup(@StringRes val title: Int, @StringRes val note: Int? = null) {
    NAVIGATION(R.string.group_navigation),
    ARROWS(R.string.group_arrows),
    SLIPSTREAM(R.string.slipstream),
    MEDIA(R.string.media),
    SOUND(R.string.group_volume),
    /** Android gives these no meaning. */
    APP(R.string.group_app_keys, R.string.group_app_keys_note),
    KEYBOARD(R.string.group_keyboard),
    FUNCTION(R.string.group_function_keys),
    GAMEPAD(R.string.group_gamepad),
}

/** What a press can do. [key] is the Android key it sends, where it's just that; [detail] what isn't plain from the [title]. */
enum class Action(val title: Wording, val group: ActionGroup?, val key: Int? = null, @StringRes val detail: Int? = null) {
    PREVIOUS(R.string.action_previous, ActionGroup.NAVIGATION, detail = R.string.action_previous_detail),
    NEXT(R.string.action_next, ActionGroup.NAVIGATION, detail = R.string.action_next_detail),
    SELECT(R.string.basic_select, ActionGroup.NAVIGATION, KeyEvent.KEYCODE_DPAD_CENTER),
    BACK(R.string.back, ActionGroup.NAVIGATION, KeyEvent.KEYCODE_BACK),

    UP(R.string.up, ActionGroup.ARROWS, KeyEvent.KEYCODE_DPAD_UP),
    DOWN(R.string.down, ActionGroup.ARROWS, KeyEvent.KEYCODE_DPAD_DOWN),
    LEFT(R.string.left, ActionGroup.ARROWS, KeyEvent.KEYCODE_DPAD_LEFT),
    RIGHT(R.string.right, ActionGroup.ARROWS, KeyEvent.KEYCODE_DPAD_RIGHT),

    /** The device's, not a scheme's to choose: see [Controls.dashPresses]. */
    DASH(R.string.dash, null),
    VOICE(R.string.action_voice, ActionGroup.SLIPSTREAM, KeyEvent.KEYCODE_VOICE_ASSIST),

    PLAY_PAUSE(R.string.action_play_pause, ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
    PREVIOUS_TRACK(R.string.playing_previous, ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_PREVIOUS),
    NEXT_TRACK(R.string.playing_next, ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_NEXT),
    REWIND(R.string.action_rewind, ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_REWIND),
    FAST_FORWARD(R.string.action_fast_forward, ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD),
    STOP(R.string.action_stop, ActionGroup.MEDIA, KeyEvent.KEYCODE_MEDIA_STOP),

    VOLUME_UP(R.string.action_volume_up, ActionGroup.SOUND, KeyEvent.KEYCODE_VOLUME_UP),
    VOLUME_DOWN(R.string.action_volume_down, ActionGroup.SOUND, KeyEvent.KEYCODE_VOLUME_DOWN),
    MUTE(R.string.action_mute, ActionGroup.SOUND, KeyEvent.KEYCODE_VOLUME_MUTE),
    HEADSET(R.string.action_headset, ActionGroup.SOUND, KeyEvent.KEYCODE_HEADSETHOOK, R.string.action_headset_detail),

    GAMEPAD_1(wording(R.string.action_app_key, 1), ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_1),
    GAMEPAD_2(wording(R.string.action_app_key, 2), ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_2),
    GAMEPAD_3(wording(R.string.action_app_key, 3), ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_3),
    GAMEPAD_4(wording(R.string.action_app_key, 4), ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_4),
    GAMEPAD_5(wording(R.string.action_app_key, 5), ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_5),
    GAMEPAD_6(wording(R.string.action_app_key, 6), ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_6),
    GAMEPAD_7(wording(R.string.action_app_key, 7), ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_7),
    GAMEPAD_8(wording(R.string.action_app_key, 8), ActionGroup.APP, KeyEvent.KEYCODE_BUTTON_8),

    ENTER(R.string.action_enter, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_ENTER),
    SPACE(R.string.action_space, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_SPACE),
    ESCAPE(R.string.action_escape, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_ESCAPE),
    PAGE_UP(R.string.action_page_up, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_PAGE_UP),
    PAGE_DOWN(R.string.action_page_down, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_PAGE_DOWN),
    START(R.string.action_home_key, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_MOVE_HOME, R.string.action_home_key_detail),
    END(R.string.action_end_key, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_MOVE_END, R.string.action_end_key_detail),
    PLUS(R.string.action_plus, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_PLUS),
    MINUS(R.string.action_minus, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_MINUS),
    ZOOM_IN(R.string.action_zoom_in, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_ZOOM_IN),
    ZOOM_OUT(R.string.action_zoom_out, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_ZOOM_OUT),
    MENU(R.string.action_menu, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_MENU),
    SEARCH(R.string.action_search, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_SEARCH),
    CAMERA(R.string.action_camera, ActionGroup.KEYBOARD, KeyEvent.KEYCODE_CAMERA),

    F1(Wording.Plain("F1"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F1),
    F2(Wording.Plain("F2"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F2),
    F3(Wording.Plain("F3"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F3),
    F4(Wording.Plain("F4"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F4),
    F5(Wording.Plain("F5"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F5),
    F6(Wording.Plain("F6"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F6),
    F7(Wording.Plain("F7"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F7),
    F8(Wording.Plain("F8"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F8),
    F9(Wording.Plain("F9"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F9),
    F10(Wording.Plain("F10"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F10),
    F11(Wording.Plain("F11"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F11),
    F12(Wording.Plain("F12"), ActionGroup.FUNCTION, KeyEvent.KEYCODE_F12),

    BUTTON_A(Wording.Plain("A"), ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_A),
    BUTTON_B(Wording.Plain("B"), ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_B),
    BUTTON_X(Wording.Plain("X"), ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_X),
    BUTTON_Y(Wording.Plain("Y"), ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_Y),
    BUTTON_L1(R.string.action_l1, ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_L1),
    BUTTON_R1(R.string.action_r1, ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_R1),
    BUTTON_START(R.string.action_start, ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_START),
    BUTTON_SELECT(R.string.action_select_button, ActionGroup.GAMEPAD, KeyEvent.KEYCODE_BUTTON_SELECT),

    /** Only in [Controls.dash]. */
    CLOSE_DASH(R.string.action_hide_dash, null),

    NONE(R.string.action_nothing, null);

    constructor(@StringRes title: Int, group: ActionGroup?, key: Int? = null, @StringRes detail: Int? = null) :
        this(wording(title), group, key, detail)

    companion object {
        /** Released as HOME. */
        fun saved(name: String) = if (name == "HOME") DASH else entries.firstOrNull { it.name == name }
    }
}

/** A way to press a button. */
data class ButtonPress(val input: Input, val gesture: Gesture)

/** What each button does. See [Presses]. */
sealed interface Scheme {
    val id: String
    val title: Wording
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

    fun action(press: ButtonPress) = action(press.input, press.gesture)

    fun opensDash(input: Input) = Gesture.entries.any { action(input, it) == Action.DASH }

    /** The same, but for what its buttons do. */
    fun doing(actions: Map<Input, Action>, doublePress: Map<Input, Action>, longPress: Map<Input, Action>): Scheme

    /**
     * As it works on a [type] where the [dash] presses open the dash, and nothing else does. A built-in's
     * action that loses its only press takes another of the same button's.
     */
    fun around(dash: Set<ButtonPress>, type: SwitchgearType): Scheme {
        fun Map<Input, Action>.of(gesture: Gesture) = entries.associate { (input, action) -> ButtonPress(input, gesture) to action }
        val all = actions.of(Gesture.PRESS) + doublePress.of(Gesture.TWICE) + longPress.of(Gesture.HOLD)
        val kept = all.filter { (press, action) -> action != Action.DASH && press !in dash }
        val moved = if (this is BuiltIn) dash.mapNotNull { press ->
            val lost = action(press).takeIf { it != Action.NONE && it != Action.DASH && it !in kept.values } ?: return@mapNotNull null
            listOf(Gesture.HOLD, Gesture.TWICE).filter { it in type.gestures(press.input) }.map { ButtonPress(press.input, it) }
                .firstOrNull { it !in dash && it !in kept }?.let { it to lost }
        }.toMap() else emptyMap()
        val does = kept + moved + dash.associateWith { Action.DASH }
        fun by(gesture: Gesture) = does.filterKeys { it.gesture == gesture }.mapKeys { it.key.input }
        return doing(by(Gesture.PRESS), by(Gesture.TWICE), by(Gesture.HOLD))
    }

    /** One a [SwitchgearType] comes with. */
    data class BuiltIn(
        override val id: String,
        @StringRes val name: Int,
        override val actions: Map<Input, Action>,
        override val doublePress: Map<Input, Action> = emptyMap(),
        override val longPress: Map<Input, Action> = emptyMap(),
    ) : Scheme {
        override val title get() = wording(name)

        override fun doing(actions: Map<Input, Action>, doublePress: Map<Input, Action>, longPress: Map<Input, Action>) =
            copy(actions = actions, doublePress = doublePress, longPress = longPress)
    }

    /** Where a scheme is used on the device at [address]: in [app], or by default for null. */
    data class Place(val address: String, val app: String?)

    /** The user's, for the [SwitchgearType.id] in [type], and [place]; null suits any. A place has one per type. [base]: the built-in it was made from, where known. */
    data class Custom(
        override val id: String,
        val name: String,
        override val actions: Map<Input, Action> = emptyMap(),
        override val doublePress: Map<Input, Action> = emptyMap(),
        override val longPress: Map<Input, Action> = emptyMap(),
        val type: String? = null,
        val place: Place? = null,
        val base: String? = null,
    ) : Scheme {
        override val title get() = if (place == null) Wording.Plain(name) else wording(R.string.scheme_custom)

        override fun doing(actions: Map<Input, Action>, doublePress: Map<Input, Action>, longPress: Map<Input, Action>) =
            copy(actions = actions, doublePress = doublePress, longPress = longPress)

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
            "direct", R.string.d_pad,
            mapOf(
                Input.UP to Action.UP, Input.DOWN to Action.DOWN,
                Input.LEFT to Action.LEFT, Input.RIGHT to Action.RIGHT,
                Input.SELECT to Action.SELECT, Input.BACK to Action.BACK,
                Input.VOICE to Action.VOICE,
            ),
        )

        /** Up and down step through what's on screen. */
        val NAVIGATION = BuiltIn(
            "step", R.string.group_navigation, DPAD.actions + mapOf(Input.UP to Action.PREVIOUS, Input.DOWN to Action.NEXT),
        )
    }
}
