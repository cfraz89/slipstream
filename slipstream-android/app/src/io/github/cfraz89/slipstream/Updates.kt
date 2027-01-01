package io.github.cfraz89.slipstream

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** Slipstream's own updates, from its GitHub releases. */
object Updates {
    private const val TAG = "slipstream"
    private const val REPO = "cfraz89/slipstream"
    private const val TAG_PREFIX = "slipstream-v"
    /** The rolling pre-release of main's latest build; with "-<build>", the one that's kept. */
    private const val DEV_TAG = "slipstream-dev"
    /** Release titles: "Slipstream <version> (build <n>)", or without a build before there were any. */
    private val TITLE = Regex("""^Slipstream (\S+)(?: \(build (\d+)\))?$""")
    /** GitHub's most per request. */
    const val PAGE = 100
    private const val CHECK_MS = 6 * 60 * 60 * 1000L
    private const val TIMEOUT_MS = 15_000
    private const val CHANNEL = "update_channel"

    /** Each offers the ones before it too. */
    enum class Channel(@StringRes val label: Int, @StringRes val summary: Int) {
        STABLE(R.string.channel_stable, R.string.channel_stable_detail),
        BETA(R.string.channel_beta, R.string.channel_beta_detail),
        DEV(R.string.channel_dev, R.string.channel_dev_detail),
    }

    /** [build] is null for releases from before build numbers, [notes] is HTML, and [apk] a URL. */
    class Release(
        val tag: String,
        val version: String,
        val build: Long?,
        val channel: Channel,
        val published: Instant,
        val notes: String,
        val apk: String,
    ) {
        /** What sets it apart on its channel: dev builds share a version. */
        val name = if (channel == Channel.DEV && build != null) wording(R.string.build, build) else Wording.Plain("v$version")

        /** In place of an install that can be swapped for builds from [oldest] on. */
        fun replaces(oldest: Long): Boolean = build != null && build >= oldest
    }

    sealed interface Install {
        data object Idle : Install

        sealed interface Running : Install {
            val release: Release
        }

        /** [progress] from 0 to 1; null when the size is unknown. */
        data class Downloading(override val release: Release, val progress: Float?) : Running

        data class Installing(override val release: Release) : Running
    }

    var install by shared { mutableStateOf<Install>(Install.Idle) }
        private set

    val installing get() = install != Install.Idle

    /** Finished so far; a new one may change what's [available]. */
    var checks by shared { mutableIntStateOf(0) }
        private set

    var checking by shared { mutableStateOf(false) }
        private set

    private val releases = Refreshed<Unit, List<Release>>("slipstream-update-check", CHECK_MS, { main { checks++ } }) {
        checking = true
        try {
            fetch()
        } finally {
            checking = false
        }
    }

    fun channel(context: Context): Channel =
        Profiles.global(context).getString(CHANNEL, null)?.let { runCatching { Channel.valueOf(it) }.getOrNull() } ?: Channel.STABLE

    fun setChannel(context: Context, channel: Channel) {
        Profiles.global(context).edit().putString(CHANNEL, channel.name).apply()
    }

    fun installed(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    fun build(context: Context): Long = context.resources.getInteger(R.integer.build).toLong()

    fun isInstalled(context: Context, release: Release): Boolean =
        release.version == installed(context) && (release.build == null || release.build == build(context))

    /** Whether Android would put [release] in place of this one, keeping its data. */
    fun replaceable(context: Context, release: Release): Boolean =
        release.replaces(context.resources.getInteger(R.integer.oldest_swappable).toLong())

    /** Null where it wasn't built from git. */
    fun commit(context: Context): String? = context.getString(R.string.git_commit).ifEmpty { null }

    /** The installed version, build and commit, for showing. */
    fun label(context: Context): String =
        listOfNotNull("v${installed(context)}", context.getString(R.string.build_inline, build(context)), commit(context))
            .joinToString(" · ")

    /** Every channel's; checks in the background when that's stale. */
    fun all(): Loadable<List<Release>> = releases.get(Unit)

    /** A newer Slipstream on the chosen channel, or null where there's none; checks as [all]. */
    fun available(context: Context): Loadable<Release?> = all().map { it.on(channel(context)).newerThan(build(context)) }

    /** What [channel] offers, newest first. */
    fun List<Release>.on(channel: Channel): List<Release> =
        filter { it.channel <= channel }.sortedWith(compareByDescending<Release> { it.build }.thenByDescending { it.published })

    /** The newest above [build], of a list from [on]. */
    fun List<Release>.newerThan(build: Long): Release? = firstOrNull()?.takeIf { it.build != null && it.build > build }

    /** Checks again now, [all] giving the last result until it's done. */
    fun recheck() {
        releases.expire()
        all()
    }

    @Synchronized
    fun install(context: Context, release: Release) {
        val app = context.applicationContext
        if (installing) return
        install = Install.Downloading(release, null)
        Thread({ installNow(app, release) }, "slipstream-install").start()
    }

    private fun installNow(context: Context, release: Release) {
        try {
            val apk = download(context, release)
            // Through the shell server it needs no prompt, and reopens once replaced.
            if (Shell.install(apk, context.packageName)) return
            session(context, apk)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't install ${release.apk}", e)
            failed(context)
        }
    }

    private fun session(context: Context, apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setSize(apk.length())
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) } }
            val intent = Intent(context, InstallReceiver::class.java)
            val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_MUTABLE)
            session.commit(pending.intentSender)
        }
        apk.delete()
    }

    private fun download(context: Context, release: Release): File {
        val file = File(context.cacheDir, "update.apk")
        val connection = URL(release.apk).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        done += read
                        if (total > 0) install = Install.Downloading(release, done.toFloat() / total)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        install = Install.Installing(release)
        return file
    }

    /** Every release on GitHub; throws where they can't be read. */
    private fun fetch(): List<Release> = try {
        releases(everyPage(page))
    } catch (e: IOException) {
        Log.w(TAG, "No release info", e)
        throw e
    } catch (e: org.json.JSONException) {
        Log.w(TAG, "Unreadable release info", e)
        throw e
    }

    /** [page]s from 1 to the first that isn't full. */
    fun everyPage(page: (Int) -> List<JSONObject>): List<JSONObject> = buildList {
        var number = 1
        do {
            val got = page(number++)
            addAll(got)
        } while (got.size == PAGE)
    }

    /** A page of GitHub's releases, by number; tests stand in for it. */
    @Volatile var page: (Int) -> List<JSONObject> = ::githubPage

    fun githubPage(number: Int): List<JSONObject> {
        val url = URL("https://api.github.com/repos/$REPO/releases?per_page=$PAGE&page=$number")
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        // Notes as HTML.
        connection.setRequestProperty("Accept", "application/vnd.github.html+json")
        return try {
            val status = connection.responseCode
            refusal(status, connection.getHeaderField("X-RateLimit-Remaining"))?.let { throw Refused(status, it) }
            JSONArray(connection.inputStream.bufferedReader().readText()).objects()
        } finally {
            connection.disconnect()
        }
    }

    private class Refused(status: Int, override val reason: Wording) : IOException("HTTP $status"), Worded

    /** Why GitHub's answer has no releases, or null where it does; [remaining] is what's left of its hourly limit. */
    fun refusal(status: Int, remaining: String?): Wording? = when {
        status == 200 -> null
        status == 429 || status == 403 && remaining == "0" -> wording(R.string.github_too_many)
        else -> wording(R.string.github_error, status)
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

    /** The app's releases among GitHub's, each build once. */
    fun releases(json: List<JSONObject>): List<Release> {
        val (rolling, kept) = json.filter { !it.optBoolean("draft") }.mapNotNull(::release).partition { it.tag == DEV_TAG }
        return (kept + rolling).distinctBy { it.version to it.build }
    }

    /** Null for one that isn't the app's, or is a test build. */
    private fun release(json: JSONObject): Release? {
        val tag = json.getString("tag_name")
        val channel = when {
            tag == DEV_TAG || tag.startsWith("$DEV_TAG-") -> Channel.DEV
            !tag.startsWith(TAG_PREFIX) -> return null
            json.optBoolean("prerelease") -> Channel.BETA
            else -> Channel.STABLE
        }
        val (version, build) = TITLE.find(json.optString("name"))?.destructured ?: return null
        val apk = json.getJSONArray("assets").objects()
            .firstOrNull { it.getString("name").endsWith(".apk") && "debug" !in it.getString("name") } ?: return null
        return Release(
            tag, version, build.toLongOrNull(), channel,
            published = Instant.parse(json.getString("published_at")),
            notes = json.optString("body_html"),
            apk = apk.getString("browser_download_url"),
        )
    }

    private fun main(block: () -> Unit) = Handler(Looper.getMainLooper()).post(block)

    private fun failed(context: Context) {
        install = Install.Idle
        main { PhoneRemoteActivity.failed(wording(R.string.install_failed)) }
    }

    /** The installer's progress: the confirmation to show, then the outcome. */
    class InstallReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                PackageInstaller.STATUS_SUCCESS -> install = Install.Idle
                else -> {
                    Log.w(TAG, "Install ended: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                    install = Install.Idle
                    if (status != PackageInstaller.STATUS_FAILURE_ABORTED) failed(context)
                }
            }
        }
    }
}
