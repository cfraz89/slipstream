package io.github.cfraz89.slipstream

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Insets
import android.view.Display
import android.view.WindowInsets
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RemoteScreenTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun disconnectAsksFirst() = onRemote { remote ->
        assertEquals(Display.DEFAULT_DISPLAY, remote.display?.displayId)
        val disconnect = screen.onNodeWithContentDescription("Disconnect")
        val back = screen.onAllNodesWithContentDescription("Back").onFirst()
        assertTrue(disconnect.fetchSemanticsNode().boundsInRoot.bottom < back.fetchSemanticsNode().boundsInRoot.top)
        disconnect.performClick()
        screen.onNodeWithText("Disconnect?").assertExists()
        screen.onNodeWithText("Cancel").performClick()
        screen.onNodeWithText("Disconnect?").assertDoesNotExist()
        assertTrue(PhoneRemoteActivity.connected)
    }

    /** Opened from an app being typed in. */
    @Test
    fun keyboardLeavesItAsItIs() = onRemote { remote ->
        val back = screen.onAllNodesWithContentDescription("Back").onFirst()
        val before = back.fetchSemanticsNode().boundsInRoot
        instrumentation.runOnMainSync {
            val root = remote.window.decorView
            val keyboard = Insets.of(0, 0, 0, root.height * 2 / 5)
            root.dispatchApplyWindowInsets(
                WindowInsets.Builder(root.rootWindowInsets)
                    .setInsets(WindowInsets.Type.ime(), keyboard).setVisible(WindowInsets.Type.ime(), true).build(),
            )
        }
        assertEquals(before, back.fetchSemanticsNode().boundsInRoot)
    }
}

/** [block] with the phone remote up, as in a session. */
fun onRemote(block: (Activity) -> Unit) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val intent = Intent(instrumentation.targetContext, PhoneRemoteActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val options = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
    instrumentation.runOnMainSync { PhoneRemoteActivity.connected = true }
    try {
        val remote = instrumentation.startActivitySync(intent, options.toBundle())
        try {
            block(remote)
        } finally {
            instrumentation.runOnMainSync { remote.finish() }
        }
    } finally {
        instrumentation.runOnMainSync { PhoneRemoteActivity.connected = false }
    }
}
