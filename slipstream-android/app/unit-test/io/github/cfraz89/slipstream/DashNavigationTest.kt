package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.AppHistory
import io.github.cfraz89.slipstream.launcher.Inside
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
        Section.SETTINGS to listOf(
            ItemKey("mapping", inside = Inside.Choices(listOf(ItemKey("standard"), ItemKey("dpad")), "dpad")),
            ItemKey("theme", inside = Inside.Choices(listOf("light", "dark", "system").map { ItemKey(it, closes = false) }, "system")),
            ItemKey("scale", inside = Inside.Steps(ItemKey("larger", closes = false), ItemKey("smaller", closes = false))),
        ),
    )
    private val keys = DashKeys(items, mapOf(Section.SHORTCUTS to "music"))

    private fun press(
        vararg presses: DashKey, from: Section = Section.SHORTCUTS, covered: Boolean = true, keys: DashKeys = this.keys,
        at: Place = Place.Start(from),
    ): DashOutcome {
        var out = DashOutcome(Open(at))
        for (key in presses) out = DashNavigation.press((out.state as Open).place!!, key, keys, covered, NOW)
        return out
    }

    /** From where it opens. */
    private fun layered(vararg presses: DashKey) = press(*presses, at =DashNavigation.start(layered = true))

    @Test
    fun layeredItOpensOnTheMenuBarAndMenusChangeOnlyThere() {
        fun place(vararg presses: DashKey) = (layered(*presses).state as Open).place
        assertEquals(Place.OnMenu(Section.SHORTCUTS), place())
        assertEquals(Place.OnMenu(Section.ALL_APPS), place(DOWN))
        assertEquals(Place.Start(Section.ALL_APPS), place(DOWN, IN))
        assertEquals(Place.OnMenu(Section.ALL_APPS), place(DOWN, IN, DOWN, OUT))
        assertEquals(DashChoice(Section.SHORTCUTS, "music"), layered(IN, IN).choice)
        assertEquals(DashOutcome(Closed(NOW)), layered(OUT))
        assertEquals(Place.Start(Section.SHORTCUTS), DashNavigation.start(layered = false))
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
        assertEquals(Place.Start(Section.SETTINGS), place(*Array(menus - 1) { NEXT_MENU }))
        assertEquals(DashOutcome(Closed(NOW)), press(*Array(menus) { NEXT_MENU }))
        assertEquals(Place.Start(Section.SETTINGS), place(PREVIOUS_MENU))
    }

    @Test
    fun upAndDownGoRoundTheItems() {
        assertEquals(Place.OnItem(Section.SHORTCUTS, "radio", 2), place(DOWN))
        assertEquals(Place.OnItem(Section.SHORTCUTS, "maps", 0), place(DOWN, DOWN))
        assertEquals(Place.OnItem(Section.SHORTCUTS, "radio", 2), place(UP, UP))
        assertEquals(Place.OnItem(Section.ALL_APPS, "atlas", 1), place(DOWN, from = Section.ALL_APPS))
        assertEquals(Place.OnItem(Section.ALL_APPS, "camera", 3), place(UP, from = Section.ALL_APPS))
    }

    /** 0 1 2 / 3 4 5 / 6 7 */
    @Test
    fun aGridsArrowsMoveByRowAndColumnAndChangeMenuAtItsEdges() {
        val apps = Section.ALL_APPS
        val grid = DashKeys(items + (apps to List(8) { ItemKey("$it") }), columns = mapOf(apps to 3))
        fun from(index: Int, vararg presses: DashKey) = (press(*presses, keys = grid, at = Place.OnItem(apps, "$index", index)).state as Open).place
        fun on(index: Int) = Place.OnItem(apps, "$index", index)
        assertEquals(on(4), from(1, DOWN))
        assertEquals("a short last row", on(7), from(5, DOWN))
        assertEquals(on(1), from(7, DOWN))
        assertEquals(on(6), from(0, UP))
        assertEquals("round to a short last row", on(7), from(2, UP))
        assertEquals(on(5), from(3, NEXT_MENU, NEXT_MENU))
        assertEquals(on(3), from(4, PREVIOUS_MENU))
        assertEquals(Place.Start(Section.NOTIFICATIONS), from(5, NEXT_MENU))
        assertEquals(Place.Start(Section.NOTIFICATIONS), from(7, NEXT_MENU))
        assertEquals(Place.Start(Section.SHORTCUTS), from(3, PREVIOUS_MENU))
        assertEquals("the menu bar's not in it", Place.OnMenu(Section.NOTIFICATIONS), from(3, OUT, NEXT_MENU))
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
        assertEquals(Place.OnMenu(Section.SETTINGS), place(OUT, UP))
        assertEquals(Place.OnMenu(Section.SHORTCUTS), place(OUT, UP, DOWN))
        assertEquals(Place.OnMenu(Section.SETTINGS), place(OUT, DOWN, from = Section.MEDIA))
        assertEquals(Place.Start(Section.ALL_APPS), place(OUT, DOWN, IN))
        assertEquals("nothing in it", Place.OnMenu(Section.NOTIFICATIONS), place(OUT, IN, from = Section.NOTIFICATIONS))
    }

    @Test
    fun theNextMenuKeepsToTheMenuBar() {
        assertEquals(Place.OnMenu(Section.ALL_APPS), place(OUT, NEXT_MENU))
        assertEquals(Place.OnMenu(Section.SETTINGS), place(OUT, PREVIOUS_MENU))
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
        assertEquals(DashOutcome(Open(Place.Start(Section.SHORTCUTS))), press(CLOSE, covered = false))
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

    private fun inSettings(vararg presses: DashKey) = press(*presses, from = Section.SETTINGS)

    @Test
    fun aSettingsLayerStartsOnTheOneInUse() {
        assertEquals(DashOutcome(Open(Place.Within(Section.SETTINGS, "mapping"))), inSettings(IN))
        assertEquals("dpad", keys.highlighted(Place.Within(Section.SETTINGS, "mapping")))
        assertEquals(DashOutcome(Closed(NOW), DashChoice(Section.SETTINGS, "dpad")), inSettings(IN, IN))
        assertEquals(DashChoice(Section.SETTINGS, "standard"), inSettings(IN, DOWN, IN).choice)
        assertEquals("it doesn't go round", Place.Within(Section.SETTINGS, "theme", "light"), (inSettings(DOWN, IN, DOWN).state as Open).place)
    }

    @Test
    fun backOrChoosingLeavesALayerForItsItem() {
        val theme = Open(Place.OnItem(Section.SETTINGS, "theme", 1))
        assertEquals(DashOutcome(theme), inSettings(DOWN, IN, OUT))
        assertEquals(DashOutcome(theme, DashChoice(Section.SETTINGS, "dark")), inSettings(DOWN, IN, UP, IN))
        assertEquals(DashOutcome(Open(Place.OnMenu(Section.SETTINGS))), inSettings(DOWN, IN, OUT, OUT))
        assertEquals(DashOutcome(Closed(NOW)), inSettings(DOWN, IN, CLOSE))
    }

    @Test
    fun upAndDownStepTheScaleUntilDone() {
        val scale = Open(Place.Within(Section.SETTINGS, "scale"))
        assertEquals(DashOutcome(scale, DashChoice(Section.SETTINGS, "larger")), inSettings(UP, IN, UP))
        assertEquals(DashOutcome(scale, DashChoice(Section.SETTINGS, "smaller")), inSettings(UP, IN, DOWN))
        for (done in listOf(IN, OUT)) assertEquals(DashOutcome(Open(Place.OnItem(Section.SETTINGS, "scale", 2))), inSettings(UP, IN, UP, done))
    }

    @Test
    fun aLayerWhoseItemHasGoneIsLeft() {
        val within = Place.Within(Section.SETTINGS, "mapping", "standard")
        val touchOnly = DashKeys(items + (Section.SETTINGS to items.getValue(Section.SETTINGS).drop(1)))
        assertEquals("theme", touchOnly.highlighted(within))
        for (key in listOf(UP, IN, OUT)) assertNull(press(key, keys = touchOnly, at = within).choice)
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
        val on = Place.OnItem(Section.SHORTCUTS, "music", 1)
        fun choose(vararg apps: String) = press(IN, keys = DashKeys(mapOf(Section.SHORTCUTS to apps.map { ItemKey(it) }), emptyMap()), at = on)
        assertEquals(DashChoice(Section.SHORTCUTS, "music"), choose("new", "maps", "music").choice)
        assertEquals(DashChoice(Section.SHORTCUTS, "maps"), choose("maps").choice)
        assertEquals(DashOutcome(Open(on)), choose())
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
