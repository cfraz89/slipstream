package io.github.cfraz89.slipstream

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.launcher.PhoneDash

/** Switchgear keys in Slipstream mode, through the device's mode. */
object Switchgear {
    /** The device releases select within a few ms, too fast for the press to show. */
    private const val SELECT_HOLD_MS = 150L

    class Pressed(val input: Input)

    /** The last input to go down, for settings to light; a new object each press. */
    var pressed by shared { mutableStateOf<Pressed?>(null) }
        private set

    /** Serialises keys from the core's threads. */
    private val handler = Handler(HandlerThread("slipstream-switchgear").apply { start() }.looper)
    /** For [presses]; set before each press. */
    private var context: Context? = null
    private val presses = Presses(handler) { action, down -> context?.let { perform(it, action, down) } }
    private val remotePresses = Presses(handler) { action, down ->
        if (action != Action.DASH) context?.let { perform(it, action, down) } else if (down) PhoneDash.open()
    }

    fun key(context: Context, code: Int, down: Boolean) {
        handler.post {
            this.context = context.applicationContext
            val input = Input.of(code)
            if (input == null) {
                DeviceDisplay.key(context, code, down)
                return@post
            }
            if (down) pressed = Pressed(input)
            val controls = Mappings.active(context)
            val mode = Modes.current(context, controls, Dash.front)
            presses.press(if (Dash.isOpen) controls.dash(mode) else mode, input, down)
        }
    }

    private val remoteControls by lazy { Controls(SwitchgearType.any, listOf(Mapping.DPAD)) }

    /** The phone remote's, always [Mapping.DPAD]. */
    fun remote(context: Context, code: Int, down: Boolean) = fromPhone(context, code, down) { remoteControls to Mapping.DPAD }

    /** The phone remote's copy of the device's, in the same mode. */
    fun copied(context: Context, code: Int, down: Boolean) = fromPhone(context, code, down) {
        val controls = Mappings.active(context)
        controls to Modes.current(context, controls, Dash.front)
    }

    private fun fromPhone(context: Context, code: Int, down: Boolean, use: () -> Pair<Controls, Mapping>) {
        handler.post {
            this.context = context.applicationContext
            val input = Input.of(code)
            if (input == null) {
                DeviceDisplay.key(context, code, down)
                return@post
            }
            val (controls, mode) = use()
            // What opens the dash opens the phone's, with the device's open too.
            remotePresses.press(if (Dash.isOpen && !mode.opensDash(input)) controls.dash(mode) else mode, input, down)
        }
    }

    private fun perform(context: Context, action: Action, down: Boolean) {
        if (Dash.claims(context, action, down)) return
        when (action) {
            // Tab reaches everything in order, wrapping; arrows only reach neighbours.
            Action.NEXT -> DeviceDisplay.inject(KeyEvent.KEYCODE_TAB, down, 0)
            Action.PREVIOUS -> DeviceDisplay.inject(
                KeyEvent.KEYCODE_TAB, down, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON,
            )
            Action.SELECT -> select(context, down)
            Action.BACK -> {
                if (down) ScreenStream.current?.cue(true)
                DeviceDisplay.key(context, KeyEvent.KEYCODE_BACK, down)
            }
            else -> action.key?.let { DeviceDisplay.key(context, it, down) }
        }
    }

    /** Sent on release, held [SELECT_HOLD_MS]. */
    private fun select(context: Context, down: Boolean) {
        if (down) return
        ScreenStream.current?.cue(false)
        DeviceDisplay.key(context, KeyEvent.KEYCODE_DPAD_CENTER, true)
        handler.postDelayed({ DeviceDisplay.key(context, KeyEvent.KEYCODE_DPAD_CENTER, false) }, SELECT_HOLD_MS)
    }
}
