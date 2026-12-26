package io.github.cfraz89.slipstream.launcher

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The playing session, else the latest. Needs [MediaListener] enabled to see other apps' sessions. */
class NowPlaying(private val context: Context) {
    /** [app]: the package playing it. */
    data class Track(val title: String, val artist: String, val playing: Boolean, val app: String)

    /** Null with nothing to play. */
    var track by mutableStateOf<Track?>(null)
        private set

    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, MediaListener::class.java)
    private var controller: MediaController? = null

    private val sessionsChanged =
        MediaSessionManager.OnActiveSessionsChangedListener { follow(it.orEmpty()) }

    private val changes = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = show()
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            // Another session may have taken over playing.
            follow(activeSessions())
        }

        override fun onSessionDestroyed() = follow(activeSessions())
    }

    fun start() {
        try {
            sessions.addOnActiveSessionsChangedListener(sessionsChanged, listener)
        } catch (e: SecurityException) {
            // Listener not enabled.
            track = null
            return
        }
        follow(activeSessions())
    }

    fun stop() {
        sessions.removeOnActiveSessionsChangedListener(sessionsChanged)
        controller?.unregisterCallback(changes)
        controller = null
    }

    fun previous() {
        controller?.transportControls?.skipToPrevious()
    }

    fun next() {
        controller?.transportControls?.skipToNext()
    }

    fun toggle() {
        val controls = controller?.transportControls ?: return
        if (isPlaying(controller)) controls.pause() else controls.play()
    }

    private fun activeSessions(): List<MediaController> = try {
        sessions.getActiveSessions(listener)
    } catch (e: SecurityException) {
        emptyList()
    }

    private fun follow(active: List<MediaController>) {
        val next = active.firstOrNull { isPlaying(it) } ?: active.firstOrNull()
        if (next?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(changes)
            controller = next
            next?.registerCallback(changes)
        }
        show()
    }

    private fun show() {
        val playing = controller
        val metadata = playing?.metadata
        val name = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        if (playing == null || name.isNullOrBlank()) {
            track = null
            return
        }
        track = Track(
            title = name,
            artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                ?: appName(playing.packageName),
            playing = isPlaying(playing),
            app = playing.packageName,
        )
    }

    private fun isPlaying(controller: MediaController?) =
        controller?.playbackState?.state == PlaybackState.STATE_PLAYING

    private fun appName(pkg: String): String = try {
        context.packageManager.getApplicationLabel(
            context.packageManager.getApplicationInfo(pkg, 0),
        ).toString()
    } catch (e: Exception) {
        ""
    }
}
