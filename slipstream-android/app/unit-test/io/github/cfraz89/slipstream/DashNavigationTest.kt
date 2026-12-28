package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.AppHistory
import io.github.cfraz89.slipstream.launcher.ItemKey
import io.github.cfraz89.slipstream.launcher.MediaKeys
import io.github.cfraz89.slipstream.launcher.DashChoice
import io.github.cfraz89.slipstream.launcher.DashKey
import io.github.cfraz89.slipstream.launcher.DashKey.CLOSE
import io.github.cfraz89.slipstream.launcher.DashKey.DOWN
import io.github.cfraz89.slipstream.launcher.DashKey.IN
import io.github.cfraz89.slipstream.launcher.DashKey.NEXT_MENU
import io.github.cfraz89.slipstream.launcher.DashKey.OUT
import io.github.cfraz89.slipstream.launcher.DashKey.PREVIOUS_MENU
import io.github.cfraz89.slipstream.launcher.DashKey.UP
import io.github.cfraz89.slipstream.launcher.DashKeys
import io.github.cfraz89.slipstream.launcher.DashNavigation
import io.github.cfraz89.slipstream.launcher.DashOutcome
import io.github.cfraz89.slipstream.launcher.DashState
import io.github.cfraz89.slipstream.launcher.DashState.Closed
import io.github.cfraz89.slipstream.launcher.DashState.Open
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DashNavigationTest {
    private val items = mapOf(
        Section.SHORTCUTS to listOf("maps", "music", "radio").map { ItemKey(it) },
        Section.ALL_APPS to listOf("alarm", "atlas", "bank", "camera").map { ItemKey(it) },
        Section.NOTIFICATIONS to emptyList(),
        Section.MEDIA to listOf(MediaKeys.PREVIOUS, MediaKeys.TOGGLE, MediaKeys.NEXT).map { ItemKey(it, closes = false) },
        Section.BUTTONS to listOf(ItemKey("standard"), ItemKey("dpad")),
    )
    private val keys = DashKeys(items, mapOf(Section.SHORTCUTS to "music", Section.BUTTONS to "dpad"))

    private fun press(
        vararg presses: DashKey, from: Section = Section.SHORTCUTS, covered: Boolean = true, keys: DashKeys = this.keys,
    ): DashOutcome {
        var out = DashOutcome(Open(Place.Start(from)))
        for (key in presses) out = DashNavigation.press(out.state as Open, key, keys, covered, NOW)
        return out
    }

    private fun place(vararg presses: DashKey, from: Section = Section.SHORTCUTS) = (press(*presses, from = from).state as Open).place

    @Test
    fun theFirstMenuStartsOnThePreviousApp() {
        assertEquals(DashOutcome(Closed(NOW), DashChoice(Section.SHORTCUTS, "music")), press(IN))
        assertEquals(DashChoice(Section.SHORTCUTS, "maps"), press(IN, keys = DashKeys(items, emptyMap())).choice)
    }

    @Test
    fun withNoAppBehindTheMenusGoRoundBothWays() {
        val order = Section.entries + Section.SHORTCUTS
        fun after(presses: Int, key: DashKey) = press(*Array(presses) { key }, covered = false).state
        assertEquals(order.map { Open(Place.Start(it)) }, order.indices.map { after(it, NEXT_MENU) })
        assertEquals(order.reversed().map { Open(Place.Start(it)) }, order.indices.map { after(it, PREVIOUS_MENU) })
        assertEquals(Place.Start(Section.ALL_APPS), place(DOWN, NEXT_MENU))
    }

    @Test
    fun theNextMenuAfterTheLastClosesIt() {
        val menus = Section.entries.size
        assertEquals(Place.Start(Section.BUTTONS), place(*Array(menus - 1) { NEXT_MENU }))
        assertEquals(DashOutcome(Closed(NOW)), press(*Array(menus) { NEXT_MENU }))
        assertEquals(Place.Start(Section.BUTTONS), place(PREVIOUS_MENU))
    }

    @Test
    fun aMenuThatIsntShownIsSkipped() {
        val touchOnly = DashKeys(items - Section.BUTTONS, emptyMap())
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
    fun outGoesToTheMenuBarThenCloses() {
        for (menu in Section.entries) {
            assertEquals(DashOutcome(Open(Place.OnMenu(menu))), press(DOWN, OUT, from = menu))
            assertEquals(DashOutcome(Closed(NOW)), press(DOWN, OUT, OUT, from = menu))
        }
    }

    @Test
    fun theMenuBarGoesRoundTheMenusAndIntoOne() {
        assertEquals(Place.OnMenu(Section.ALL_APPS), place(OUT, DOWN))
        assertEquals(Place.OnMenu(Section.BUTTONS), place(OUT, UP))
        assertEquals(Place.OnMenu(Section.SHORTCUTS), place(OUT, UP, DOWN))
        assertEquals(Place.OnMenu(Section.BUTTONS), place(OUT, DOWN, from = Section.MEDIA))
        assertEquals(Place.Start(Section.ALL_APPS), place(OUT, DOWN, IN))
        assertEquals("nothing in it", Place.OnMenu(Section.NOTIFICATIONS), place(OUT, IN, from = Section.NOTIFICATIONS))
    }

    @Test
    fun theNextMenuKeepsToTheMenuBar() {
        assertEquals(Place.OnMenu(Section.ALL_APPS), place(OUT, NEXT_MENU))
        assertEquals(Place.OnMenu(Section.BUTTONS), place(OUT, PREVIOUS_MENU))
    }

    @Test
    fun closeClosesFromAnywhere() {
        for (menu in Section.entries) for (presses in listOf(arrayOf(CLOSE), arrayOf(DOWN, CLOSE), arrayOf(OUT, CLOSE))) {
            assertEquals(DashOutcome(Closed(NOW)), press(*presses, from = menu))
        }
    }

    @Test
    fun withNoAppBehindItStaysOpen() {
        assertEquals(DashOutcome(Open(Place.OnMenu(Section.SHORTCUTS))), press(OUT, OUT, covered = false))
        assertEquals(DashOutcome(Open()), press(CLOSE, covered = false))
    }

    @Test
    fun mediaWorksItsControlsWithoutAHighlight() {
        val open = Open(Place.Start(Section.MEDIA))
        for ((key, control) in mapOf(UP to MediaKeys.PREVIOUS, IN to MediaKeys.TOGGLE, DOWN to MediaKeys.NEXT)) {
            assertEquals(DashOutcome(open, DashChoice(Section.MEDIA, control)), press(key, from = Section.MEDIA))
        }
        val idle = DashKeys(mapOf(Section.MEDIA to listOf(ItemKey(MediaKeys.TOGGLE, closes = false))), emptyMap())
        assertEquals(DashOutcome(open), press(UP, from = Section.MEDIA, keys = idle))
        assertEquals(DashChoice(Section.MEDIA, MediaKeys.TOGGLE), press(IN, from = Section.MEDIA, keys = idle).choice)
    }

    @Test
    fun buttonsStartsOnTheModeInUse() {
        assertEquals(DashOutcome(Closed(NOW), DashChoice(Section.BUTTONS, "dpad")), press(IN, from = Section.BUTTONS))
    }

    @Test
    fun anItemThatStaysOpenSaysWhereTheHighlightGoes() {
        val notes = DashKeys(
            mapOf(Section.NOTIFICATIONS to listOf(ItemKey("alex", closes = false), ItemKey("read", closes = false, then = "alex"), ItemKey(":clear", closes = false))),
            emptyMap(),
        )
        val read = press(DOWN, IN, from = Section.NOTIFICATIONS, keys = notes)
        assertEquals(DashOutcome(Open(Place.OnItem(Section.NOTIFICATIONS, "alex", 0)), DashChoice(Section.NOTIFICATIONS, "read")), read)
    }

    @Test
    fun anEmptyMenuOnlyLeaves() {
        val empty = Open(Place.Start(Section.NOTIFICATIONS))
        for (key in listOf(UP, DOWN, IN)) assertEquals(DashOutcome(empty), press(key, from = Section.NOTIFICATIONS))
        assertEquals(Place.Start(Section.MEDIA), place(NEXT_MENU, from = Section.NOTIFICATIONS))
    }

    @Test
    fun theHighlightFollowsItsItem() {
        val on = Open(Place.OnItem(Section.SHORTCUTS, "music", 1))
        fun choose(vararg apps: String) =
            DashNavigation.press(on, IN, DashKeys(mapOf(Section.SHORTCUTS to apps.map { ItemKey(it) }), emptyMap()), true, NOW)
        assertEquals(DashChoice(Section.SHORTCUTS, "music"), choose("new", "maps", "music").choice)
        assertEquals(DashChoice(Section.SHORTCUTS, "maps"), choose("maps").choice)
        assertEquals(DashOutcome(on), choose())
    }

    @Test
    fun anAppComingUpClosesIt() {
        assertEquals(Closed(NOW), DashNavigation.settle(Open(), was = false, covered = true, NOW))
        // Opened over an app.
        assertEquals(Open(), DashNavigation.settle(Open(), was = true, covered = true, NOW))
    }

    @Test
    fun itReturnsOnceNoAppIsLeft() {
        val closed: DashState = Closed(NOW)
        assertEquals(closed, DashNavigation.settle(closed, was = true, covered = true, NOW + 60_000))
        assertEquals(closed, DashNavigation.settle(closed, was = false, covered = false, NOW + 1_000))
        assertEquals(Open(), DashNavigation.settle(closed, was = true, covered = false, NOW + DashNavigation.SETTLE_MS))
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
