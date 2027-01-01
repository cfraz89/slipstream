package io.github.cfraz89.slipstream

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.view.Display
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket

/** Updates' versions and their pages, with releases standing in for GitHub's. */
@RunWith(AndroidJUnit4::class)
class VersionsScreenTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val apks = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    private val channel = Updates.channel(context)
    private var settings: Activity? = null

    private fun release(tag: String, title: String, changes: String) = JSONObject()
        .put("tag_name", tag)
        .put("name", title)
        .put("prerelease", true)
        .put("published_at", "2026-12-01T10:00:00Z")
        .put("body_html", "<ul><li>$changes</li></ul>")
        .put(
            "assets",
            JSONArray().put(
                JSONObject().put("name", "Slipstream.apk").put("browser_download_url", "https://127.0.0.1:${apks.localPort}/$tag.apk"),
            ),
        )

    @After
    fun reset() {
        settings?.let { instrumentation.runOnMainSync { it.finish() } }
        apks.close()
        Updates.setChannel(context, channel)
        Updates.page = Updates::githubPage
    }

    private fun shown(text: String) = try {
        screen.waitUntil(20_000) {
            runCatching { screen.onNodeWithText(text, substring = true).assertExists() }.isSuccess
        }
    } catch (e: ComposeTimeoutException) {
        val texts = screen.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
            .map { it.config.getOrNull(SemanticsProperties.Text)?.joinToString() }
        throw AssertionError("\"$text\" not on screen once: $texts", e)
    }

    private fun open(text: String) {
        shown(text)
        screen.onNodeWithText(text, substring = true).performClick()
    }

    /** The version with [change], which may be below the screen. */
    private fun openVersion(change: String) {
        screen.waitUntil(20_000) {
            runCatching { screen.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(change)) }.isSuccess
        }
        open(change)
    }

    private fun openUpdates() {
        // Clears the last test's releases.
        val checks = Updates.checks
        Updates.recheck()
        screen.waitUntil(20_000) { Updates.checks > checks }
        settings = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY).toBundle(),
        )
        open("General")
        open("Updates")
        shown(context.getString(channel.summary))
        screen.onNodeWithText("Dev").performClick()
    }

    private fun openUpdatesWithVersions() {
        val installed = "Slipstream ${Updates.installed(context)} (build ${Updates.build(context)})"
        Updates.page = {
            listOf(
                release("slipstream-dev-1", installed, "This one"),
                release("slipstream-dev-200", "Slipstream 0.0.2-dev (build 200)","Quicker joins"),
                release("slipstream-v0.0.1", "Slipstream 0.0.1", "First release"),
            )
        }
        openUpdates()
    }

    @Test
    fun anOlderBuildShowsItsChangesAndInstalls() {
        openUpdatesWithVersions()
        openVersion("Quicker joins")
        shown("v0.0.2-dev · ")
        screen.onNodeWithText("Download").assertDoesNotExist()
        apks.soTimeout = 20_000
        screen.onNodeWithText("Install").performClick()
        val download = apks.accept()
        shown("Downloading")
        screen.onNodeWithText("Install").assertDoesNotExist()
        // Fails the download, which returns to idle.
        download.close()
        shown("Install")
    }

    @Test
    fun aVersionAndroidWouldRefuseOffersADownload() {
        openUpdatesWithVersions()
        openVersion("First release")
        shown("Uninstall Slipstream first")
        screen.onNodeWithText("Download").assertExists()
        screen.onNodeWithText("Install").assertDoesNotExist()
    }

    @Test
    fun theInstalledVersionSaysSo() {
        openUpdatesWithVersions()
        openVersion("This one")
        shown("Changes")
        screen.onNodeWithText("Installed").assertExists()
        screen.onNodeWithText("Install").assertDoesNotExist()
    }

    @Test
    fun aFailedCheckSaysSo() {
        Updates.page = { throw IOException("test") }
        openUpdates()
        shown("Couldn't check")
        screen.onNodeWithText("Up to date").assertDoesNotExist()
    }

    @Test
    fun checkingAgainOffersWhatsNew() {
        openUpdatesWithVersions()
        shown("Up to date")
        screen.onNode(hasText("Up to date") and hasClickAction()).assertDoesNotExist()
        val newer = Updates.build(context) + 1
        Updates.page = { listOf(release("slipstream-dev-$newer", "Slipstream 99.0.0-dev (build $newer)", "Newer")) }
        screen.waitUntil(20_000) { !Updates.checking }
        screen.onNodeWithContentDescription("Check for updates").performClick()
        shown("Update available")
        shown("Build $newer")
        shown("Newer")
        screen.onNodeWithText("Update").assertExists()
        screen.onNodeWithText("Up to date").assertDoesNotExist()
    }
}
