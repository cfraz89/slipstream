package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.AppHistory
import io.github.cfraz89.slipstream.launcher.ItemKey
import io.github.cfraz89.slipstream.launcher.MediaKeys
import io.github.cfraz89.slipstream.launcher.OverlayChoice
import io.github.cfraz89.slipstream.launcher.OverlayKey
import io.github.cfraz89.slipstream.launcher.OverlayKey.DOWN
import io.github.cfraz89.slipstream.launcher.OverlayKey.IN
import io.github.cfraz89.slipstream.launcher.OverlayKey.NEXT_MENU
import io.github.cfraz89.slipstream.launcher.OverlayKey.OUT
import io.github.cfraz89.slipstream.launcher.OverlayKey.PREVIOUS_MENU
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
        Section.SHORTCUTS to listOf("maps", "music", "radio").map { ItemKey(it) },
        Section.ALL_APPS to listOf("alarm", "atlas", "bank", "camera").map { ItemKey(it) },
        Section.NOTIFICATIONS to emptyList(),
        Section.MEDIA to listOf(MediaKeys.PREVIOUS, MediaKeys.TOGGLE, MediaKeys.NEXT).map { ItemKey(it, closes = false) },
        Section.BUTTONS to listOf(ItemKey("standard"), ItemKey("dpad")),
    )
    private val keys = OverlayKeys(items, mapOf(Section.SHORTCUTS to "music", Section.BUTTONS to "dpad"))

    private fun press(
        vararg presses: OverlayKey, from: Section = Section.SHORTCUTS, covered: Boolean = true, keys: OverlayKeys = this.keys,
    ): OverlayOutcome {
        var out = OverlayOutcome(Open(Place.Start(from)))
        for (key in presses) out = OverlayNavigation.press(out.state as Open, key, keys, covered, NOW)
        return out
    }

    private fun place(vararg presses: OverlayKey, from: Section = Section.SHORTCUTS) = (press(*presses, from = from).state as Open).place

    @Test
    fun theFirstMenuStartsOnThePreviousApp() {
        assertEquals(OverlayOutcome(Closed(NOW), OverlayChoice(Section.SHORTCUTS, "music")), press(IN))
        assertEquals(OverlayChoice(Section.SHORTCUTS, "maps"), press(IN, keys = OverlayKeys(items, emptyMap())).choice)
    }

    @Test
    fun withNoAppBehindTheMenusGoRoundBothWays() {
        val order = Section.entries + Section.SHORTCUTS
        fun after(presses: Int, key: OverlayKey) = press(*Array(presses) { key }, covered = false).state
        assertEquals(order.map { Open(Place.Start(it)) }, order.indices.map { after(it, NEXT_MENU) })
        assertEquals(order.reversed().map { Open(Place.Start(it)) }, order.indices.map { after(it, PREVIOUS_MENU) })
        assertEquals(Place.Start(Section.ALL_APPS), place(DOWN, NEXT_MENU))
    }

    @Test
    fun theNextMenuAfterTheLastClosesIt() {
        val menus = Section.entries.size
        assertEquals(Place.Start(Section.BUTTONS), place(*Array(menus - 1) { NEXT_MENU }))
        assertEquals(OverlayOutcome(Closed(NOW)), press(*Array(menus) { NEXT_MENU }))
        assertEquals(Place.Start(Section.BUTTONS), place(PREVIOUS_MENU))
    }

    @Test
    fun aMenuThatIsntShownIsSkipped() {
        val touchOnly = OverlayKeys(items - Section.BUTTONS, emptyMap())
        assertEquals(Open(Place.Start(Section.MEDIA)), press(PREVIOUS_MENU, keys = touchOnly).state)
        assertEquals(Open(Place.Start(Section.SHORTCUTS)), press(NEXT_MENU, from = Section.MEDIA, covered = false, keys = touchOnly).state)
        assertEquals(Closed(NOW), press(NEXT_MENU, from = Section.MEDIA, keys = touchOnly).state)
    }

    @Test
    fun upAndDownGoRoundTheItems() {
        assertEquals(Place.OnItem(Section.SHORTCUTS, "radio", 2), place(DOWN))
        assertEquals(Place.OnItem(Section.SHORTCUTS, "maps", 0), place(DOWN, DOWN))
        assertEquals(Place.OnItem(Section.SHORTCUTS, "radio", 2), place(UP, UP))
        assertEquals(Place.OnItem(Section.ALL_APPS, "atlas", 1), place(DOWN, from = Section.ALL_APPS))
        assertEquals(Place.OnItem(Section.ALL_APPS, "camera", 3), place(UP, from = Section.ALL_APPS))
    }

    @Test
    fun outClosesFromAnyMenu() {
        for (menu in Section.entries) assertEquals(OverlayOutcome(Closed(NOW)), press(DOWN, OUT, from = menu))
    }

    @Test
    fun withNoAppBehindItStaysOpen() {
        assertEquals(OverlayOutcome(Open()), press(OUT, covered = false))
    }

    @Test
    fun mediaWorksItsControlsWithoutAHighlight() {
        val open = Open(Place.Start(Section.MEDIA))
        for ((key, control) in mapOf(UP to MediaKeys.PREVIOUS, IN to MediaKeys.TOGGLE, DOWN to MediaKeys.NEXT)) {
            assertEquals(OverlayOutcome(open, OverlayChoice(Section.MEDIA, control)), press(key, from = Section.MEDIA))
        }
        val idle = OverlayKeys(mapOf(Section.MEDIA to listOf(ItemKey(MediaKeys.TOGGLE, closes = false))), emptyMap())
        assertEquals(OverlayOutcome(open), press(UP, from = Section.MEDIA, keys = idle))
        assertEquals(OverlayChoice(Section.MEDIA, MediaKeys.TOGGLE), press(IN, from = Section.MEDIA, keys = idle).choice)
    }

    @Test
    fun buttonsStartsOnTheOtherMode() {
        assertEquals(OverlayOutcome(Closed(NOW), OverlayChoice(Section.BUTTONS, "dpad")), press(IN, from = Section.BUTTONS))
    }

    @Test
    fun anItemThatStaysOpenSaysWhereTheHighlightGoes() {
        val notes = OverlayKeys(
            mapOf(Section.NOTIFICATIONS to listOf(ItemKey("alex", closes = false), ItemKey("read", closes = false, then = "alex"), ItemKey(":clear", closes = false))),
            emptyMap(),
        )
        val read = press(DOWN, IN, from = Section.NOTIFICATIONS, keys = notes)
        assertEquals(OverlayOutcome(Open(Place.OnItem(Section.NOTIFICATIONS, "alex", 0)), OverlayChoice(Section.NOTIFICATIONS, "read")), read)
    }

    @Test
    fun anEmptyMenuOnlyLeaves() {
        val empty = Open(Place.Start(Section.NOTIFICATIONS))
        for (key in listOf(UP, DOWN, IN)) assertEquals(OverlayOutcome(empty), press(key, from = Section.NOTIFICATIONS))
        assertEquals(Place.Start(Section.MEDIA), place(NEXT_MENU, from = Section.NOTIFICATIONS))
        assertEquals(Closed(NOW), press(OUT, from = Section.NOTIFICATIONS).state)
    }

    @Test
    fun theHighlightFollowsItsItem() {
        val on = Open(Place.OnItem(Section.SHORTCUTS, "music", 1))
        fun choose(vararg apps: String) =
            OverlayNavigation.press(on, IN, OverlayKeys(mapOf(Section.SHORTCUTS to apps.map { ItemKey(it) }), emptyMap()), true, NOW)
        assertEquals(OverlayChoice(Section.SHORTCUTS, "music"), choose("new", "maps", "music").choice)
        assertEquals(OverlayChoice(Section.SHORTCUTS, "maps"), choose("maps").choice)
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
