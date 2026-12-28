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
        keys: Set<OverlayKey>, section: Section = Section.SHORTCUTS, lastApp: Boolean = false, last: Boolean = false, covered: Boolean = true,
        opener: PadPress? = null,
    ): List<OverlayHint> {
        val mode = OverlayMode("m", "Mode", emptyMap(), emptyList(), emptySet(), opener)
        val pad = OverlayPad(PadShape.RING, listOf(mode), 0, keys.associateWith(::press))
        return OverlayHint.of(pad, section, lastApp, last, covered).map { it.second }
    }

    @Test
    fun onlyWhatTheButtonsDo() {
        assertEquals(listOf(OverlayHint.NEXT, OverlayHint.PREVIOUS, OverlayHint.SELECT, OverlayHint.NEXT_MENU), hints(dial))
        assertEquals(
            listOf(
                OverlayHint.NEXT, OverlayHint.PREVIOUS, OverlayHint.SELECT, OverlayHint.NEXT_MENU, OverlayHint.PREVIOUS_MENU,
                OverlayHint.CLOSE,
            ),
            hints(OverlayKey.entries.toSet()),
        )
    }

    @Test
    fun closingIsOfferedOnlyOverAnApp() {
        assertEquals(OverlayHint.CLOSE, hints(dial, last = true).last())
        assertEquals(OverlayHint.NEXT_MENU, hints(dial, last = true, covered = false).last())
        assertEquals(emptyList<OverlayHint>(), hints(setOf(OverlayKey.OUT), covered = false))
    }

    @Test
    fun mediaPlaysAndPauses() {
        assertEquals(listOf(OverlayHint.PLAY), hints(setOf(OverlayKey.IN), Section.MEDIA))
    }

    @Test
    fun gettingBetweenAppsIsARowApart() {
        val opener = PadPress("Hold middle", PadPlace.MIDDLE)
        fun quick(lastApp: Boolean) = hints(dial, lastApp = lastApp, opener = opener).filter { it.quick }
        assertEquals(listOf(OverlayHint.HOME, OverlayHint.LAST_APP), quick(lastApp = true))
        assertEquals(listOf(OverlayHint.HOME), quick(lastApp = false))
    }

    @Test
    fun whatOpensItSaysWhatElseItDoesButNotThatItCloses() {
        assertEquals(listOf(OverlayHint.HOME, OverlayHint.NEXT_MENU), hints(setOf(OverlayKey.NEXT_MENU), opener = press(OverlayKey.NEXT_MENU)))
        assertEquals(listOf(OverlayHint.HOME), hints(setOf(OverlayKey.OUT), opener = press(OverlayKey.OUT)))
    }
}
