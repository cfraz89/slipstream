package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.Guide
import io.github.cfraz89.slipstream.launcher.GuideEvent
import io.github.cfraz89.slipstream.launcher.GuideEvent.Pressed
import io.github.cfraz89.slipstream.launcher.GuideStep
import io.github.cfraz89.slipstream.launcher.OverlayKey
import io.github.cfraz89.slipstream.launcher.OverlayMode
import io.github.cfraz89.slipstream.launcher.OverlayPad
import io.github.cfraz89.slipstream.launcher.PadPress
import io.github.cfraz89.slipstream.launcher.steps
import org.junit.Assert.assertEquals
import org.junit.Test

class GuideTest {
    private fun pad(opener: PadPress?, vararg keys: OverlayKey) = OverlayPad(
        PadShape.RING, listOf(OverlayMode("m", "Mode", emptyMap(), emptyList(), emptySet(), opener)), 0,
        keys.associateWith { PadPress(it.name, null) },
    )

    private val middle = PadPress("Middle", PadPlace.MIDDLE)

    @Test
    fun eachStepWaitsForWhatItAsks() {
        val steps = pad(middle, *OverlayKey.entries.toTypedArray()).steps
        var step: GuideStep? = steps.first()
        val seen = mutableListOf(step)
        for (event in listOf(
            Pressed(OverlayKey.IN), Pressed(OverlayKey.DOWN), Pressed(OverlayKey.UP), Pressed(OverlayKey.PREVIOUS_MENU),
            Pressed(OverlayKey.IN), GuideEvent.Reopened, Pressed(OverlayKey.OUT),
        )) {
            step = step?.let { Guide.after(it, event, steps) }
            seen += step
        }
        assertEquals(
            listOf(
                GuideStep.MOVE, GuideStep.MOVE, GuideStep.NEXT_MENU, GuideStep.NEXT_MENU,
                GuideStep.GO_IN, GuideStep.REOPEN, GuideStep.GO_OUT, null,
            ),
            seen,
        )
    }

    @Test
    fun onlyStepsTheButtonsCanDo() {
        val none: OverlayPad? = null
        assertEquals(listOf(GuideStep.TOUCH), none.steps)
        assertEquals(
            listOf(GuideStep.MOVE, GuideStep.NEXT_MENU, GuideStep.REOPEN),
            pad(middle, OverlayKey.UP, OverlayKey.DOWN, OverlayKey.NEXT_MENU).steps,
        )
        assertEquals(listOf(GuideStep.MOVE, GuideStep.GO_IN), pad(null, OverlayKey.DOWN, OverlayKey.IN).steps)
    }
}
