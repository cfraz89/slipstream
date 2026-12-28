package io.github.cfraz89.slipstream

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.view.Display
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
