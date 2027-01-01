package io.github.cfraz89.slipstream

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize

/** What touching drawn buttons does, given which. */
sealed interface ButtonTouch<T> {
    /** A tap chooses one. */
    data class Pick<T>(val onPick: (T) -> Unit) : ButtonTouch<T>

    /** Follows the finger down and up, so one can be held. */
    data class Press<T>(val onPress: (T, down: Boolean) -> Unit) : ButtonTouch<T>
}

/** For buttons named another way. */
fun <T, R> ButtonTouch<T>.named(by: (R) -> T): ButtonTouch<R> = when (this) {
    is ButtonTouch.Pick -> ButtonTouch.Pick { onPick(by(it)) }
    is ButtonTouch.Press -> ButtonTouch.Press { button, down -> onPress(by(button), down) }
}

/** [button] is touched anywhere here. */
@Composable
fun <T> Modifier.touches(touch: ButtonTouch<T>?, button: T): Modifier = when (touch) {
    null -> this
    is ButtonTouch.Pick -> clickable { touch.onPick(button) }
    is ButtonTouch.Press -> semantics {
        role = Role.Button
        onClick {
            touch.onPress(button, true)
            touch.onPress(button, false)
            true
        }
    }.touchesAt(touch) { _, _ -> button }
}

/** The button [at] a place here is touched, if one is. */
@Composable
internal fun <T> Modifier.touchesAt(touch: ButtonTouch<T>?, at: (Offset, IntSize) -> T?): Modifier {
    val latest by rememberUpdatedState(touch)
    val find by rememberUpdatedState(at)
    return when (touch) {
        null -> this
        is ButtonTouch.Pick -> pointerInput(Unit) {
            detectTapGestures { tap -> find(tap, size)?.let { (latest as? ButtonTouch.Pick)?.onPick(it) } }
        }
        is ButtonTouch.Press -> pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val button = find(down.position, size) ?: return@awaitEachGesture
                val press = latest as? ButtonTouch.Press ?: return@awaitEachGesture
                down.consume()
                press.onPress(button, true)
                try {
                    waitForUpOrCancellation()
                } finally {
                    press.onPress(button, false)
                }
            }
        }
    }
}
