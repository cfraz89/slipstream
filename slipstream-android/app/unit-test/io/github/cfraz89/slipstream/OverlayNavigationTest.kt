package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.AppHistory
import io.github.cfraz89.slipstream.launcher.ItemKey
import io.github.cfraz89.slipstream.launcher.OverlayChoice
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
    private val items = mapOf(
        Section.APPS to listOf("maps", "music", "radio").map { ItemKey(it) },
        Section.ALL_APPS to listOf("alarm", "atlas", "bank", "camera").map { ItemKey(it) },
        Section.MEDIA to listOf(ItemKey("pause", closes = false), ItemKey("open")),
    )
    private val keys = OverlayKeys(items, previousApp = "music")

    private fun press(vararg presses: OverlayKey, covered: Boolean = true, keys: OverlayKeys = this.keys): OverlayOutcome {
        var out = OverlayOutcome(Open())
        for (key in presses) out = OverlayNavigation.press(out.state as Open, key, keys, covered, NOW)
        return out
    }

    private fun place(vararg presses: OverlayKey) = (press(*presses).state as Open).place

    @Test
    fun rightOpensThePreviousApp() {
        assertEquals(OverlayOutcome(Closed(NOW), OverlayChoice(Section.APPS, "music")), press(IN))
        assertEquals(OverlayChoice(Section.APPS, "maps"), press(IN, keys = OverlayKeys(items)).choice)
    }

    @Test
    fun middleGoesRoundTheMenus() {
        val order = listOf(Section.APPS, Section.ALL_APPS, Section.NOTIFICATIONS, Section.MEDIA, Section.APPS)
        assertEquals(order.map { Place.Start(it) }, order.indices.map { presses -> place(*Array(presses) { MIDDLE }) })
        assertEquals(Place.Start(Section.ALL_APPS), place(DOWN, MIDDLE))
    }

    @Test
    fun upAndDownGoRoundTheItems() {
        assertEquals(Place.OnItem(Section.APPS, "radio", 2), place(DOWN))
        assertEquals(Place.OnItem(Section.APPS, "maps", 0), place(DOWN, DOWN))
        assertEquals(Place.OnItem(Section.APPS, "radio", 2), place(UP, UP))
        assertEquals(Place.OnItem(Section.ALL_APPS, "atlas", 1), place(MIDDLE, DOWN))
        assertEquals(Place.OnItem(Section.ALL_APPS, "camera", 3), place(MIDDLE, UP))
    }

    @Test
    fun leftClosesFromAnyMenu() {
        for (menus in Section.entries.indices) {
            assertEquals(OverlayOutcome(Closed(NOW)), press(*Array(menus) { MIDDLE }, DOWN, OUT))
        }
    }

    @Test
    fun withNoAppBehindItStaysOpen() {
        assertEquals(OverlayOutcome(Open()), press(OUT, covered = false))
    }

    @Test
    fun mediaControlsKeepItOpen() {
        val paused = press(MIDDLE, MIDDLE, MIDDLE, IN)
        assertEquals(OverlayChoice(Section.MEDIA, "pause"), paused.choice)
        assertEquals(Open(Place.OnItem(Section.MEDIA, "pause", 0)), paused.state)
        assertEquals(Closed(NOW), press(MIDDLE, MIDDLE, MIDDLE, DOWN, IN).state)
    }

    @Test
    fun anEmptyMenuOnlyLeaves() {
        val empty = Open(Place.Start(Section.NOTIFICATIONS))
        for (key in listOf(UP, DOWN, IN)) assertEquals(OverlayOutcome(empty), press(MIDDLE, MIDDLE, key))
        assertEquals(Place.Start(Section.MEDIA), place(MIDDLE, MIDDLE, MIDDLE))
        assertEquals(Closed(NOW), press(MIDDLE, MIDDLE, OUT).state)
    }

    @Test
    fun theHighlightFollowsItsItem() {
        val on = Open(Place.OnItem(Section.APPS, "music", 1))
        fun choose(vararg apps: String) =
            OverlayNavigation.press(on, IN, OverlayKeys(mapOf(Section.APPS to apps.map { ItemKey(it) })), true, NOW)
        assertEquals(OverlayChoice(Section.APPS, "music"), choose("new", "maps", "music").choice)
        assertEquals(OverlayChoice(Section.APPS, "maps"), choose("maps").choice)
        assertEquals(OverlayOutcome(on), choose())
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
    fun thePreviousAppIsTheLastOtherListed() {
        val listed = listOf("maps", "music", "radio")
        val history = listOf("maps", "radio", "music").fold(emptyList(), AppHistory::visited)
        assertEquals(listOf("music", "radio", "maps"), history)
        assertEquals("radio", AppHistory.previous(history, "music", listed))
        assertEquals("music", AppHistory.previous(history, null, listed))
        assertEquals("maps", AppHistory.previous(history, "music", listed - "radio"))
        assertEquals("music", AppHistory.previous(listOf("maps"), "maps", listed))
        assertNull(AppHistory.previous(history, "maps", listOf("maps")))
    }

    private companion object {
        const val NOW = 10_000L
    }
}
