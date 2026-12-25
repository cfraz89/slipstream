package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.AppHistory
import io.github.cfraz89.slipstream.launcher.ItemKey
import io.github.cfraz89.slipstream.launcher.OverlayEffect
import io.github.cfraz89.slipstream.launcher.OverlayKey
import io.github.cfraz89.slipstream.launcher.OverlayKey.DOWN
import io.github.cfraz89.slipstream.launcher.OverlayKey.IN
import io.github.cfraz89.slipstream.launcher.OverlayKey.MIDDLE
import io.github.cfraz89.slipstream.launcher.OverlayKey.OUT
import io.github.cfraz89.slipstream.launcher.OverlayKey.UP
import io.github.cfraz89.slipstream.launcher.OverlayKeys
import io.github.cfraz89.slipstream.launcher.OverlayNavigation
import io.github.cfraz89.slipstream.launcher.OverlayOutcome
import io.github.cfraz89.slipstream.launcher.OverlayState
import io.github.cfraz89.slipstream.launcher.OverlayState.Closed
import io.github.cfraz89.slipstream.launcher.OverlayState.Open
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OverlayNavigationTest {
    private val keys = OverlayKeys(
        mapOf(
            Section.APPS to listOf("maps", "music", "radio").map { ItemKey(it) },
            Section.MEDIA to listOf(ItemKey("pause", closes = false), ItemKey("open")),
            Section.ALL_APPS to listOf("alarm", "atlas", "bank", "camera").map { ItemKey(it) },
        ),
        letters = listOf("A" to listOf("alarm", "atlas"), "B" to listOf("bank"), "C" to listOf("camera")),
        previousApp = true,
    )

    private fun press(vararg presses: OverlayKey, covered: Boolean = true, keys: OverlayKeys = this.keys): OverlayOutcome {
        var out = OverlayOutcome(Open())
        for (key in presses) out = OverlayNavigation.press(out.state as Open, key, keys, covered, NOW)
        return out
    }

    private fun place(vararg presses: OverlayKey) = (press(*presses).state as Open).place

    @Test
    fun rightTwiceOpensTheFirstFavourite() {
        assertEquals(Place.OnSection(Section.APPS), Open().place)
        assertEquals(OverlayOutcome(Closed(NOW), OverlayEffect.Choose(Section.APPS, "maps")), press(IN, IN))
    }

    @Test
    fun middleOpensThePreviousApp() {
        assertEquals(OverlayOutcome(Closed(NOW), OverlayEffect.PreviousApp), press(MIDDLE))
        val alone = OverlayKeys(keys.items, keys.letters)
        assertEquals(OverlayOutcome(Open()), press(MIDDLE, keys = alone))
    }

    @Test
    fun middleInsideASectionChooses() {
        assertEquals(press(IN, DOWN, IN), press(IN, DOWN, MIDDLE))
    }

    @Test
    fun sectionsCycle() {
        assertEquals(Place.OnSection(Section.ALL_APPS), place(UP))
        assertEquals(Place.OnSection(Section.APPS), place(UP, DOWN))
        assertEquals(Place.OnSection(Section.APPS), place(*Array(Section.entries.size) { DOWN }))
    }

    @Test
    fun itemsCycle() {
        assertEquals(Place.OnItem(Section.APPS, "radio", 2), place(IN, UP))
        assertEquals(Place.OnItem(Section.APPS, "maps", 0), place(IN, UP, DOWN))
    }

    @Test
    fun leftGoesBackOutThenCloses() {
        assertEquals(Place.OnSection(Section.APPS), place(IN, DOWN, OUT))
        assertEquals(OverlayOutcome(Closed(NOW)), press(IN, OUT, OUT))
    }

    @Test
    fun withNoAppBehindItStaysOpen() {
        assertEquals(OverlayOutcome(Open()), press(OUT, covered = false))
    }

    @Test
    fun allAppsGoesByInitial() {
        assertEquals(Place.OnLetter("A"), place(UP, IN))
        assertEquals(Place.OnLetter("C"), place(UP, IN, UP))
        assertEquals(Place.OnItem(Section.ALL_APPS, "bank", 2), place(UP, IN, DOWN, IN))
        // On past the initial's last app.
        assertEquals(Place.OnItem(Section.ALL_APPS, "camera", 3), place(UP, IN, DOWN, IN, DOWN))
        assertEquals(Place.OnLetter("C"), place(UP, IN, DOWN, IN, DOWN, OUT))
        assertEquals(Place.OnSection(Section.ALL_APPS), place(UP, IN, OUT))
    }

    @Test
    fun aFewAppsNeedNoInitials() {
        val few = OverlayKeys(keys.items)
        assertEquals(Open(Place.OnItem(Section.ALL_APPS, "alarm", 0)), press(UP, IN, keys = few).state)
        assertEquals(Open(Place.OnSection(Section.ALL_APPS)), press(UP, IN, OUT, keys = few).state)
    }

    @Test
    fun mediaControlsKeepItOpen() {
        val paused = press(DOWN, IN, IN)
        assertEquals(OverlayEffect.Choose(Section.MEDIA, "pause"), paused.effect)
        assertEquals(Open(Place.OnItem(Section.MEDIA, "pause", 0)), paused.state)
        assertEquals(Closed(NOW), press(DOWN, IN, DOWN, IN).state)
    }

    @Test
    fun anEmptySectionIsNotEntered() {
        assertEquals(Place.OnSection(Section.NOTIFICATIONS), place(DOWN, DOWN, IN))
    }

    @Test
    fun theAssistantStartsStraightAway() {
        assertEquals(OverlayOutcome(Closed(NOW), OverlayEffect.Assistant), press(DOWN, DOWN, DOWN, IN))
    }

    @Test
    fun theHighlightFollowsItsItem() {
        val on = Open(Place.OnItem(Section.APPS, "music", 1))
        fun choose(vararg apps: String) =
            OverlayNavigation.press(on, IN, OverlayKeys(mapOf(Section.APPS to apps.map { ItemKey(it) })), true, NOW)
        assertEquals(OverlayEffect.Choose(Section.APPS, "music"), choose("new", "maps", "music").effect)
        assertEquals(OverlayEffect.Choose(Section.APPS, "maps"), choose("maps").effect)
        assertEquals(Open(), choose().state)
    }

    @Test
    fun anAppComingUpClosesIt() {
        assertEquals(Closed(NOW), OverlayNavigation.settle(Open(), was = false, covered = true, NOW))
        // Opened over an app.
        assertEquals(Open(), OverlayNavigation.settle(Open(), was = true, covered = true, NOW))
    }

    @Test
    fun itReturnsOnceNoAppIsLeft() {
        val closed: OverlayState = Closed(NOW)
        assertEquals(closed, OverlayNavigation.settle(closed, was = true, covered = true, NOW + 60_000))
        assertEquals(closed, OverlayNavigation.settle(closed, was = false, covered = false, NOW + 1_000))
        assertEquals(Open(), OverlayNavigation.settle(closed, was = true, covered = false, NOW + OverlayNavigation.SETTLE_MS))
    }

    @Test
    fun thePreviousAppIsTheLastOther() {
        fun previous(history: List<String>, current: String?, gone: String? = null) =
            AppHistory.previous(history, current, listOf("maps", "music")) { it != gone }
        val history = listOf("maps", "radio", "music").fold(emptyList(), AppHistory::visited)
        assertEquals(listOf("music", "radio", "maps"), history)
        assertEquals("radio", previous(history, "music"))
        assertEquals("music", previous(history, null))
        assertEquals("maps", previous(history, "music", gone = "radio"))
        assertEquals("music", previous(listOf("maps"), "maps"))
        assertNull(previous(emptyList(), "maps", gone = "music"))
    }

    private companion object {
        const val NOW = 10_000L
    }
}
