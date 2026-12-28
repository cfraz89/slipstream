package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.DashHint
import io.github.cfraz89.slipstream.launcher.DashKey
import io.github.cfraz89.slipstream.launcher.DashMode
import io.github.cfraz89.slipstream.launcher.DashPad
import io.github.cfraz89.slipstream.launcher.Inside
import io.github.cfraz89.slipstream.launcher.ItemKey
import io.github.cfraz89.slipstream.launcher.PadPress
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Test

class DashHintTest {
    private val dial = setOf(DashKey.UP, DashKey.DOWN, DashKey.IN, DashKey.NEXT_MENU)

    private fun press(key: DashKey) = PadPress(key.name, null)

    private fun hints(
        keys: Set<DashKey>, place: Place = Place.Start(Section.SHORTCUTS), covered: Boolean = true, opener: PadPress? = null,
        inside: Inside? = null,
    ): List<DashHint> {
        val mode = DashMode("m", "Mode", emptyMap(), emptyList(), emptySet(), opener)
        val pad = DashPad(Illustration.DPad, listOf(mode), 0, keys.associateWith(::press))
        return DashHint.of(pad, place, inside, covered).map { it.second }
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
        val last = Place.Start(Section.entries.last())
        assertEquals(DashHint.CLOSE, hints(dial, last).last())
        assertEquals(DashHint.NEXT_MENU, hints(dial, last, covered = false).last())
        assertEquals(emptyList<DashHint>(), hints(setOf(DashKey.CLOSE), covered = false))
        assertEquals(emptyList<DashHint>(), hints(setOf(DashKey.OUT), Place.OnMenu(Section.SHORTCUTS), covered = false))
    }

    @Test
    fun aLayerSaysWhatItsButtonsDo() {
        val within = Place.Within(Section.SETTINGS, "it")
        val arrows = setOf(DashKey.UP, DashKey.DOWN, DashKey.IN, DashKey.OUT)
        val key = ItemKey("key")
        assertEquals(
            listOf(DashHint.NEXT, DashHint.PREVIOUS, DashHint.SELECT, DashHint.BACK),
            hints(arrows, within, inside = Inside.Choices(listOf(key), "key")),
        )
        assertEquals(
            listOf(DashHint.SMALLER, DashHint.LARGER, DashHint.DONE, DashHint.BACK), hints(arrows, within, inside = Inside.Steps(key, key)),
        )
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
