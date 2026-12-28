package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.OverlayHint
import io.github.cfraz89.slipstream.launcher.OverlayKey
import io.github.cfraz89.slipstream.launcher.OverlayMode
import io.github.cfraz89.slipstream.launcher.OverlayPad
import io.github.cfraz89.slipstream.launcher.PadPress
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayHintTest {
    private val dial = setOf(OverlayKey.UP, OverlayKey.DOWN, OverlayKey.IN, OverlayKey.NEXT_MENU)

    private fun press(key: OverlayKey) = PadPress(key.name, null)

    private fun hints(
        keys: Set<OverlayKey>, section: Section = Section.SHORTCUTS, last: Boolean = false, covered: Boolean = true, opener: PadPress? = null,
    ): List<List<OverlayHint>> {
        val mode = OverlayMode("m", "Mode", emptyMap(), emptyList(), emptySet(), opener)
        return OverlayHint.of(OverlayPad(PadShape.RING, listOf(mode), 0, keys.associateWith(::press)), section, last, covered).values.toList()
    }

    @Test
    fun onlyWhatTheButtonsDo() {
        assertEquals(listOf(OverlayHint.NEXT, OverlayHint.PREVIOUS, OverlayHint.SELECT, OverlayHint.NEXT_MENU), hints(dial).flatten())
        assertEquals(
            listOf(
                OverlayHint.NEXT, OverlayHint.PREVIOUS, OverlayHint.SELECT, OverlayHint.NEXT_MENU, OverlayHint.PREVIOUS_MENU,
                OverlayHint.CLOSE,
            ),
            hints(OverlayKey.entries.toSet()).flatten(),
        )
    }

    @Test
    fun closingIsOfferedOnlyOverAnApp() {
        assertEquals(listOf(OverlayHint.CLOSE), hints(dial, last = true).last())
        assertEquals(listOf(OverlayHint.NEXT_MENU), hints(dial, last = true, covered = false).last())
        assertEquals(emptyList<List<OverlayHint>>(), hints(setOf(OverlayKey.OUT), covered = false))
    }

    @Test
    fun mediaPlaysAndPauses() {
        assertEquals(listOf(listOf(OverlayHint.PLAY)), hints(setOf(OverlayKey.IN), Section.MEDIA))
    }

    @Test
    fun whatOpensItIsHomeBesideAnythingElseItDoes() {
        assertEquals(listOf(OverlayHint.HOME), hints(dial, opener = PadPress("Hold middle", PadPlace.MIDDLE)).last())
        assertEquals(listOf(OverlayHint.NEXT_MENU, OverlayHint.HOME), hints(dial, opener = press(OverlayKey.NEXT_MENU)).last())
        assertEquals(listOf(OverlayHint.HOME), hints(setOf(OverlayKey.OUT), opener = press(OverlayKey.OUT)).last())
    }
}
