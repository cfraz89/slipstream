package io.github.cfraz89.slipstream

import android.os.Handler

/**
 * Distinguishes single, double and long presses for inputs that map them; a single press then waits
 * [DOUBLE_MS], or for another input, and fires as a tap. Other inputs pass through as held. Runs on [handler]'s thread.
 */
class Presses(private val handler: Handler, private val perform: (Action, Boolean) -> Unit) {
    private companion object {
        const val DOUBLE_MS = 300L
        const val LONG_MS = 600L
    }

    /** Awaiting a second press. */
    private var waiting: Input? = null
    private var single: Runnable? = null
    private var long: Runnable? = null
    /** Already fired as a double or long press, so its release is ignored. */
    private var consumed = false
    /** By input held, for its release: a press can change the scheme. */
    private val pressed = HashMap<Input, Scheme>()

    /** A release takes the scheme its press had over [current]. */
    fun press(current: Scheme, input: Input, down: Boolean) {
        val scheme = if (down) current else pressed.remove(input) ?: current
        if (down) pressed[input] = current
        val double = scheme.doublePress[input]
        val held = scheme.longPress[input]
        val again = waiting == input && double != null
        if (down && !again) single?.let {
            handler.removeCallbacks(it)
            it.run()
        }
        if (double == null && held == null) {
            perform(scheme.action(input), down)
            return
        }
        long?.let(handler::removeCallbacks)
        long = null
        if (down) {
            if (again) {
                single?.let(handler::removeCallbacks)
                single = null
                waiting = null
                consumed = true
                tap(double)
                return
            }
            consumed = false
            if (held != null) {
                long = Runnable {
                    long = null
                    consumed = true
                    tap(held)
                }.also { handler.postDelayed(it, LONG_MS) }
            }
            return
        }
        if (consumed) return
        val action = scheme.action(input)
        if (double == null) {
            tap(action)
            return
        }
        waiting = input
        single = Runnable {
            single = null
            waiting = null
            tap(action)
        }.also { handler.postDelayed(it, DOUBLE_MS) }
    }

    private fun tap(action: Action) {
        perform(action, true)
        perform(action, false)
    }
}
