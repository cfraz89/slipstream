package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.launcher.Note
import io.github.cfraz89.slipstream.launcher.NoteLine
import io.github.cfraz89.slipstream.launcher.NotificationGroup
import io.github.cfraz89.slipstream.launcher.Posted
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationGroupTest {
    private fun note(key: String, group: String, time: Long, conversation: Boolean = false, vararg lines: String) =
        Note(key, group, conversation, "Title $key", lines.map { NoteLine(null, it) }, "App", time)

    @Test
    fun anAppsRelatedOnesAreOneGroupInTheOrderTheyCame() {
        val group = NotificationGroup.of(listOf(note("b", "mail", 2, lines = arrayOf("two")), note("a", "mail", 1, lines = arrayOf("one")))).single()
        assertEquals("App", group.title)
        assertEquals(listOf(NoteLine("Title a", "one"), NoteLine("Title b", "two")), group.lines)
        assertEquals("b", group.latest.key)
    }

    @Test
    fun aSummaryGoesWithTheLastOfItsGroup() {
        val posted = listOf(
            Posted("mail", "mail", summary = true), Posted("a", "mail", summary = false), Posted("b", "mail", summary = false),
            Posted("chat", "chat", summary = true),
        )
        assertEquals(setOf("a"), Posted.leaving(setOf("a"), posted))
        assertEquals(setOf("a", "b", "mail"), Posted.leaving(setOf("a", "b"), posted))
    }

    @Test
    fun aConversationIsItsOwnGroup() {
        val groups = NotificationGroup.of(
            listOf(note("alex", "chat", 1, true, "Leaving", "Late"), note("sam", "chat", 3, true, "Hi"), note("rain", "weather", 2, lines = arrayOf("3 pm"))),
        )
        assertEquals(listOf("Title sam", "Title rain", "Title alex"), groups.map { it.title })
        assertEquals(listOf("Leaving", "Late"), groups.last().lines.map { it.text })
    }
}
