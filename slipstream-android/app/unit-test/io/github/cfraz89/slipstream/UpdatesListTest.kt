package io.github.cfraz89.slipstream

import android.app.Application
import io.github.cfraz89.slipstream.Updates.Channel
import io.github.cfraz89.slipstream.Updates.newerThan
import io.github.cfraz89.slipstream.Updates.on
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The versions each channel lists, from GitHub's releases. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class UpdatesListTest {
    private fun json(tag: String, title: String, day: Int, prerelease: Boolean = true, asset: String = "Slipstream.apk") = JSONObject()
        .put("tag_name", tag)
        .put("name", title)
        .put("prerelease", prerelease)
        .put("published_at", "2026-12-%02dT10:00:00Z".format(day))
        .put("body_html", "<p>$tag</p>")
        .put("assets", JSONArray().put(JSONObject().put("name", asset).put("browser_download_url", "https://example.com/$tag.apk")))

    private val releases = Updates.releases(
        listOf(
            json("slipstream-dev", "Slipstream 0.10.1-dev (build 1012)", 20),
            json("slipstream-dev-1012", "Slipstream 0.10.1-dev (build 1012)", 20),
            json("slipstream-dev-1009", "Slipstream 0.10.0-dev (build 1009)", 17),
            json("slipstream-test-touch.1", "Slipstream 0.10.0-touch.1 (build 1010)", 18),
            json("slipstream-v0.10.0", "Slipstream 0.10.0 (build 1011)", 19, prerelease = false),
            json("slipstream-v0.10.0-beta.1", "Slipstream 0.10.0-beta.1 (build 1009)", 18),
            json("slipstream-v0.9.2", "Slipstream 0.9.2", 14, prerelease = false),
            json("slipstream-v0.9.2.1", "Slipstream 0.9.2.1", 15, prerelease = false),
        ),
    )

    private fun tags(channel: Channel) = releases.on(channel).map { it.tag }

    @Test
    fun stableListsStableReleasesNewestFirst() {
        assertEquals(listOf("slipstream-v0.10.0", "slipstream-v0.9.2.1", "slipstream-v0.9.2"), tags(Channel.STABLE))
    }

    @Test
    fun betaAddsBetas() {
        assertEquals(
            listOf("slipstream-v0.10.0", "slipstream-v0.10.0-beta.1", "slipstream-v0.9.2.1", "slipstream-v0.9.2"),
            tags(Channel.BETA),
        )
    }

    @Test
    fun devListsEachBuildOnceUnderItsNumber() {
        assertEquals(
            listOf(
                "slipstream-dev-1012", "slipstream-v0.10.0", "slipstream-v0.10.0-beta.1", "slipstream-dev-1009",
                "slipstream-v0.9.2.1", "slipstream-v0.9.2",
            ),
            tags(Channel.DEV),
        )
    }

    @Test
    fun aRollingBuildWithoutANumberedOneIsListed() {
        val only = Updates.releases(listOf(json("slipstream-dev", "Slipstream 0.10.0-dev (build 163)", 1)))
        assertEquals(listOf("slipstream-dev"), only.map { it.tag })
    }

    @Test
    fun releasesWithoutAnApkAreLeftOut() {
        assertTrue(Updates.releases(listOf(json("slipstream-v1.0", "Slipstream 1.0", 1, asset = "notes.txt"))).isEmpty())
    }

    /** The pages asked for to read [total] releases. */
    private fun paged(total: Int): List<Int> {
        val asked = mutableListOf<Int>()
        val all = List(total) { JSONObject().put("id", it) }
        val got = Updates.everyPage { number ->
            asked += number
            all.drop((number - 1) * Updates.PAGE).take(Updates.PAGE)
        }
        assertEquals(all, got)
        return asked
    }

    @Test
    fun everyPageIsRead() {
        assertEquals(listOf(1), paged(0))
        assertEquals(listOf(1), paged(20))
        assertEquals(listOf(1, 2, 3), paged(250))
        assertEquals("a full last page", listOf(1, 2, 3), paged(200))
    }

    @Test
    fun githubsLimitIsToldFromOtherRefusals() {
        val limited = "Too many checks from this network. Try again within the hour."
        assertNull(Updates.refusal(200, "0"))
        assertEquals(limited, Updates.refusal(403, "0"))
        assertEquals(limited, Updates.refusal(429, null))
        assertEquals("GitHub answered with error 403", Updates.refusal(403, "12"))
        assertEquals("GitHub answered with error 500", Updates.refusal(500, null))
    }

    @Test
    fun onlyANewerBuildIsAnUpdate() {
        assertEquals("slipstream-dev-1012", releases.on(Channel.DEV).newerThan(1011)?.tag)
        assertNull(releases.on(Channel.DEV).newerThan(1012))
        assertNull(releases.on(Channel.STABLE).newerThan(1011))
    }

    @Test
    fun buildsFromTheSharedVersionCodeOnAreSwappable() {
        val oldest = RuntimeEnvironment.getApplication().resources.getInteger(R.integer.oldest_swappable).toLong()
        fun replaces(title: String) = Updates.releases(listOf(json("slipstream-dev", title, 1))).single().replaces(oldest)
        assertTrue(replaces("Slipstream 0.10.0-dev (build 268)"))
        assertTrue(replaces("Slipstream 0.10.0-dev (build 200)"))
        assertFalse(replaces("Slipstream 0.10.0-dev (build 165)"))
        assertFalse(replaces("Slipstream 0.9.2.1"))
    }
}
