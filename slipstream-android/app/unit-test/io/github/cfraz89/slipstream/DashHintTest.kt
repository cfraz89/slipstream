package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.DashHint
import io.github.cfraz89.slipstream.launcher.DashKey
import io.github.cfraz89.slipstream.launcher.DashMode
import io.github.cfraz89.slipstream.launcher.DashPad
import io.github.cfraz89.slipstream.launcher.PadPress
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Test

class DashHintTest {
    private val dial = setOf(DashKey.UP, DashKey.DOWN, DashKey.IN, DashKey.NEXT_MENU)

    private fun press(key: DashKey) = PadPress(key.name, null)

    private fun hints(
        keys: Set<DashKey>, place: Place = Place.Start(Section.SHORTCUTS), last: Boolean = false, covered: Boolean = true,
        opener: PadPress? = null,
    ): List<DashHint> {
        val mode = DashMode("m", "Mode", emptyMap(), emptyList(), emptySet(), opener)
        val pad = DashPad(Illustration.DPad, listOf(mode), 0, keys.associateWith(::press))
        return DashHint.of(pad, place, last, covered).map { it.second }
    }

    @Test
    fun onlyWhatTheButtonsDo() {
        assertEquals(listOf(DashHint.NEXT, DashHint.PREVIOUS, DashHint.SELECT, DashHint.NEXT_MENU), hints(dial))
        assertEquals(
            listOf(
                DashHint.NEXT, DashHint.PREVIOUS, DashHint.SELECT, DashHint.NEXT_MENU, DashHint.PREVIOUS_MENU,
                DashHint.MENUS, DashHint.CLOSE,
            ),
            hints(DashKey.entries.toSet()),
        )
    }

    @Test
    fun inTheMenuBarNextAndPreviousAreMenus() {
        assertEquals(
            listOf(DashHint.NEXT_MENU, DashHint.PREVIOUS_MENU, DashHint.SELECT, DashHint.CLOSE),
            hints(DashKey.entries.toSet(), Place.OnMenu(Section.MEDIA)),
        )
    }

    @Test
    fun closingIsOfferedOnlyOverAnApp() {
        assertEquals(DashHint.CLOSE, hints(dial, last = true).last())
        assertEquals(DashHint.NEXT_MENU, hints(dial, last = true, covered = false).last())
        assertEquals(emptyList<DashHint>(), hints(setOf(DashKey.CLOSE), covered = false))
        assertEquals(emptyList<DashHint>(), hints(setOf(DashKey.OUT), Place.OnMenu(Section.SHORTCUTS), covered = false))
    }

    @Test
    fun mediaPlaysAndPauses() {
        assertEquals(listOf(DashHint.PLAY), hints(setOf(DashKey.IN), Place.Start(Section.MEDIA)))
    }

    @Test
    fun whatOpensItSaysWhatElseItDoesButNotThatItCloses() {
        assertEquals(listOf(DashHint.HOME, DashHint.NEXT_MENU), hints(setOf(DashKey.NEXT_MENU), opener = press(DashKey.NEXT_MENU)))
        assertEquals(listOf(DashHint.HOME), hints(setOf(DashKey.CLOSE), opener = press(DashKey.CLOSE)))
    }
}
