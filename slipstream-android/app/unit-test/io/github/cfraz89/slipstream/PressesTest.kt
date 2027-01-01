package io.github.cfraz89.slipstream

import android.app.Application
import android.os.Handler
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PressesTest {
    private val performed = mutableListOf<Pair<Action, Boolean>>()
    private val presses = Presses(Handler(Looper.getMainLooper())) { action, down -> performed += action to down }
    private val cfmoto by lazy {
        val context = RuntimeEnvironment.getApplication()
        val address = "00:00:00:00:00:01"
        Schemes.identified(context, DeviceIdentity(null, null, "FA85", null, address = address))
        Schemes.controls(context, address)
    }
    private val dpad get() = cfmoto.modes[0]
    private val navigation get() = cfmoto.modes[1]

    private fun after(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun tap(action: Action) = listOf(action to true, action to false)

    @Test
    fun theCfmotoMiddleSelectsAtOnceOrIsHeldForTheDashInNavigation() {
        presses.press(navigation, Input.VOICE, true)
        presses.press(navigation, Input.VOICE, false)
        assertEquals(tap(Action.SELECT), performed)
        performed.clear()
        presses.press(navigation, Input.VOICE, true)
        after(LONG_MS)
        presses.press(navigation, Input.VOICE, false)
        assertEquals(tap(Action.DASH), performed)
    }

    @Test
    fun theCfmotoMiddleSelectsGoesBackTwiceOrIsHeldForTheDashAsADpad() {
        fun press() {
            presses.press(dpad, Input.VOICE, true)
            after(100)
            presses.press(dpad, Input.VOICE, false)
        }
        press()
        assertEquals(emptyList<Pair<Action, Boolean>>(), performed)
        after(DOUBLE_MS)
        assertEquals(tap(Action.SELECT), performed)
        performed.clear()
        press()
        after(100)
        press()
        after(1_000)
        assertEquals(tap(Action.BACK), performed)
        performed.clear()
        presses.press(dpad, Input.VOICE, true)
        after(LONG_MS)
        presses.press(dpad, Input.VOICE, false)
        after(1_000)
        assertEquals(tap(Action.DASH), performed)
    }

    @Test
    fun cfmotoArrowsPassThroughAsHeld() {
        presses.press(dpad, Input.UP, true)
        after(LONG_MS * 2)
        assertEquals(listOf(Action.UP to true), performed)
        presses.press(dpad, Input.UP, false)
        assertEquals(listOf(Action.UP to true, Action.UP to false), performed)
    }

    @Test
    fun aReleaseFollowsItsPressIntoAnotherScheme() {
        presses.press(dpad, Input.SELECT, true)
        presses.press(navigation, Input.SELECT, false)
        assertEquals(tap(Action.RIGHT), performed)
    }

    @Test
    fun directPassesInputsItDoesNotHoldAsHeld() {
        for (input in Input.entries - Input.SELECT) {
            performed.clear()
            presses.press(Scheme.DPAD, input, true)
            presses.press(Scheme.DPAD, input, false)
            assertEquals(input.name, Scheme.DPAD.action(input).let { listOf(it to true, it to false) }, performed)
        }
    }

    @Test
    fun aDoublePressFiresItsActionAndNotTheSingle() {
        val scheme = Scheme.Custom("m", "m", mapOf(Input.SELECT to Action.SELECT),doublePress = mapOf(Input.SELECT to Action.BACK))
        presses.press(scheme, Input.SELECT, true)
        presses.press(scheme, Input.SELECT, false)
        after(100)
        presses.press(scheme, Input.SELECT, true)
        presses.press(scheme, Input.SELECT, false)
        after(1_000)
        assertEquals(tap(Action.BACK), performed)
    }

    @Test
    fun aSinglePressWaitsOutTheDouble() {
        val scheme = Scheme.Custom("m", "m", mapOf(Input.SELECT to Action.SELECT),doublePress = mapOf(Input.SELECT to Action.BACK))
        presses.press(scheme, Input.SELECT, true)
        presses.press(scheme, Input.SELECT, false)
        after(100)
        assertEquals(emptyList<Pair<Action, Boolean>>(), performed)
        after(DOUBLE_MS)
        assertEquals(tap(Action.SELECT), performed)
    }

    @Test
    fun anotherInputFlushesAPendingSingle() {
        val scheme = Scheme.Custom(
            "m", "m", mapOf(Input.SELECT to Action.SELECT, Input.UP to Action.UP),
            doublePress = mapOf(Input.SELECT to Action.BACK, Input.UP to Action.DASH),
        )
        presses.press(scheme, Input.SELECT, true)
        presses.press(scheme, Input.SELECT, false)
        presses.press(scheme, Input.UP, true)
        assertEquals(tap(Action.SELECT), performed)
    }

    @Test
    fun anArrowRightAfterASelectComesAfterIt() {
        presses.press(dpad, Input.VOICE, true)
        presses.press(dpad, Input.VOICE, false)
        presses.press(dpad, Input.DOWN, true)
        presses.press(dpad, Input.DOWN, false)
        after(1_000)
        assertEquals(tap(Action.SELECT) + tap(Action.DOWN), performed)
    }

    private companion object {
        /** Presses' thresholds. */
        const val LONG_MS = 600L
        const val DOUBLE_MS = 300L
    }
}
