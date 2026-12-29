package io.github.cfraz89.slipstream

import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.NotificationGroup
import io.github.cfraz89.slipstream.launcher.Notifications
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/** The dash's Notifications and Media, by the device's switchgear, with the test's APK as another app. */
@RunWith(AndroidJUnit4::class)
class DashListenerTest {
    @get:Rule(order = 1) val home = HomeDisplay()

    /** Before home opens, which looks for players as it does. */
    @get:Rule(order = 0) val listening = object : ExternalResource() {
        override fun before() {
            home.sh("pm grant $APP android.permission.POST_NOTIFICATIONS; cmd notification allow_listener $LISTENER")
        }

        override fun after() {
            home.sh("cmd notification disallow_listener $LISTENER")
        }
    }

    private fun openMenu(section: Section) {
        repeat(section.ordinal) { home.press(KEYCODE_DPAD_RIGHT) }
        home.waitFor("$section", 5_000) { HomeDash.place == Place.Start(section) }
    }

    /** The other app's: the system can post at any time. */
    private fun posted() = Notifications.groups.filter { it.latest.group.startsWith("$APP|") }

    /** With no others. */
    private fun post(vararg notes: Int) {
        home.waitFor("no notifications") {
            Notifications.dismiss(Notifications.groups)
            posted().isEmpty()
        }
        for (note in notes) home.sh("am broadcast --include-stopped-packages -n $APP/$APP_ID.NotesReceiver --ei $NOTE $note")
        home.waitFor("${notes.size} notifications") { posted().size == notes.size }
    }

    private fun only(): NotificationGroup = posted().single()

    @Test
    fun aConversationExpandsAndIsMarkedAsRead() {
        post(CHAT)
        val chat = only()
        assertEquals(listOf("Leaving", "Late"), chat.lines.map { it.text })
        openMenu(Section.NOTIFICATIONS)
        home.select(chat.id)
        home.select("away:${chat.id}")
        home.waitFor("it to be marked as read") { posted().singleOrNull()?.title == READ }
        assertTrue(HomeDash.isOpen)
    }

    @Test
    fun oneSayingASingleThingOpensOnTheDevice() {
        post(TICKET)
        openMenu(Section.NOTIFICATIONS)
        home.select(only().id)
        home.waitFor("its app in front") { Dash.front == APP && home.bounds(APP) != null && !HomeDash.isOpen }
        home.waitFor("it to go") { posted().isEmpty() }
    }

    @Test
    fun aGroupThatCantBeMarkedAsReadIsDismissed() {
        post(MAIL)
        val mail = only()
        // Both can be posted in the same millisecond, so in either order.
        assertEquals(setOf("One", "Two"), mail.lines.map { it.from }.toSet())
        openMenu(Section.NOTIFICATIONS)
        home.select(mail.id)
        home.select("away:${mail.id}")
        home.waitFor("both to go") { posted().isEmpty() }
        assertTrue(HomeDash.isOpen)
    }

    @Test
    fun clearAllDismissesThemAll() {
        post(CHAT, TICKET, MAIL)
        openMenu(Section.NOTIFICATIONS)
        home.select(":clear")
        home.waitFor("all to go, the summary too") { home.sh("dumpsys notification").lines().none { "NotificationRecord(" in it && "pkg=$APP " in it } }
        home.waitFor("none in the dash", 5_000) { posted().isEmpty() }
        assertTrue(HomeDash.isOpen)
    }

    /** The other app's player: its track and whether it's playing. */
    private fun player(): Pair<Int, Boolean>? {
        val session = home.sh("dumpsys media_session").substringAfter("package=$APP\n", "").substringBefore("package=")
        val track = Regex("description=Track (-?[0-9]+)").find(session)?.groupValues?.get(1)?.toInt() ?: return null
        return track to Regex("state=PlaybackState \\{state=(PLAYING\\()?3").containsMatchIn(session)
    }

    @Test
    fun mediaWorksAnotherAppsPlayer() {
        home.sh("am start -W --display 0 -n $APP/$APP_ID.PlayerActivity")
        try {
            home.waitFor("the player") { player() == 1 to false }
            openMenu(Section.MEDIA)
            fun works(what: String, key: Int, then: Pair<Int, Boolean>) {
                home.press(key)
                home.waitFor(what, 5_000) { player() == then }
            }
            // The dash has no tracks to skip until it finds the player.
            home.waitFor("the next track") {
                home.press(KEYCODE_DPAD_DOWN)
                Thread.sleep(500)
                player() != 1 to false
            }
            val track = player()!!.first
            works("the previous track", KEYCODE_DPAD_UP, track - 1 to false)
            works("playing", KEYCODE_DPAD_CENTER, track - 1 to true)
            works("the next track, playing", KEYCODE_DPAD_DOWN, track to true)
            works("pausing", KEYCODE_DPAD_CENTER, track to false)
            assertEquals("something was highlighted", Place.Start(Section.MEDIA), HomeDash.place)
        } finally {
            home.sh("input -d 0 keyevent KEYCODE_HOME")
        }
    }

    private companion object {
        const val APP = "$APP_ID.test"
        const val LISTENER = "$APP_ID/$APP_ID.launcher.MediaListener"
    }
}
