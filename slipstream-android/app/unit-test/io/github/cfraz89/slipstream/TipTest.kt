package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.OverlayMode
import io.github.cfraz89.slipstream.launcher.OverlayPad
import io.github.cfraz89.slipstream.launcher.PadPress
import io.github.cfraz89.slipstream.launcher.Tip
import io.github.cfraz89.slipstream.launcher.tip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TipTest {
    private fun pad(opener: PadPress?) =
        OverlayPad(PadShape.RING, listOf(OverlayMode("m", "Mode", emptyMap(), emptyList(), emptySet(), opener)), 0, emptyMap())

    @Test
    fun itsOnlyWhatTheDeviceCanDo() {
        val none: OverlayPad? = null
        assertEquals(Tip.TOUCH, none.tip)
        assertEquals(Tip.REOPEN, pad(PadPress("Middle", PadPlace.MIDDLE)).tip)
        assertNull(pad(null).tip)
    }
}
