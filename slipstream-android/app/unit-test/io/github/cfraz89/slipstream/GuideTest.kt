package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.Guide
import io.github.cfraz89.slipstream.launcher.GuideEvent
import io.github.cfraz89.slipstream.launcher.GuideEvent.Pressed
import io.github.cfraz89.slipstream.launcher.GuidePad
import io.github.cfraz89.slipstream.launcher.GuideStep
import io.github.cfraz89.slipstream.launcher.OverlayKey
import org.junit.Assert.assertEquals
import org.junit.Test

class GuideTest {
    private val full = GuidePad(PadPlace.entries.toSet(), switches = true, opener = "Middle")

    @Test
    fun eachStepWaitsForWhatItAsks() {
        var step: GuideStep? = full.steps.first()
        val seen = mutableListOf(step)
        for (event in listOf(
            Pressed(OverlayKey.IN), Pressed(OverlayKey.DOWN), Pressed(OverlayKey.UP), Pressed(OverlayKey.IN),
            Pressed(OverlayKey.OUT), GuideEvent.ModeChanged, GuideEvent.Reopened,
        )) {
            step = step?.let { Guide.after(it, event, full.steps) }
            seen += step
        }
        assertEquals(
            listOf(
                GuideStep.MOVE, GuideStep.MOVE, GuideStep.GO_IN, GuideStep.GO_IN, GuideStep.GO_OUT,
                GuideStep.CHANGE_MODE, GuideStep.REOPEN, null,
            ),
            seen,
        )
    }

    @Test
    fun onlyStepsThePadCanDo() {
        assertEquals(listOf(GuideStep.TOUCH), GuidePad(emptySet(), switches = false, opener = null).steps)
        val knob = GuidePad(setOf(PadPlace.UP, PadPlace.DOWN, PadPlace.MIDDLE), switches = false, opener = "Home")
        assertEquals(listOf(GuideStep.MOVE, GuideStep.REOPEN), knob.steps)
    }
}
