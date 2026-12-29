package io.github.cfraz89.slipstream.launcher

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.Loadable

/** The playing session, else the latest with a track: some apps keep an empty one active. Needs [MediaListener] enabled to see other apps' sessions. */
class NowPlaying(private val context: Context) {
    /** [app]: the name of what's playing it. */
    data class Track(
        val title: String,
        val artist: String,
        val app: String,
        val playing: Boolean,
        val art: Bitmap?,
        val progress: Progress?,
    )

    /** In ms: [position] at elapsed realtime [at], moving at [speed]. */
    data class Progress(val position: Long, val length: Long, val at: Long, val speed: Float) {
        fun position(now: Long) = (position + ((now - at) * speed).toLong()).coerceIn(0, length)
    }

    /** Null with nothing to play. */
    var track by mutableStateOf<Loadable<Track?>>(Loadable.Loading)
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
            track = Loadable.Failed(e)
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

    /** With nothing to play, asks Android for the last player. */
    fun toggle() {
        val controls = controller?.transportControls
        when {
            controls == null -> resumeLast()
            isPlaying(controller) -> controls.pause()
            else -> controls.play()
        }
    }

    private fun resumeLast() {
        val audio = context.getSystemService(AudioManager::class.java)
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            audio.dispatchMediaKeyEvent(KeyEvent(action, KeyEvent.KEYCODE_MEDIA_PLAY))
        }
    }

    private fun activeSessions(): List<MediaController> = try {
        sessions.getActiveSessions(listener)
    } catch (e: SecurityException) {
        emptyList()
    }

    private fun follow(active: List<MediaController>) {
        val next = active.firstOrNull { isPlaying(it) } ?: active.firstOrNull { title(it) != null } ?: active.firstOrNull()
        if (next?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(changes)
            controller = next
            next?.registerCallback(changes)
        }
        show()
    }

    private fun show() {
        track = Loadable.Loaded(controller?.let(::read))
    }

    private fun title(from: MediaController) = from.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.ifBlank { null }

    private fun read(from: MediaController): Track? {
        val title = title(from) ?: return null
        val metadata = from.metadata ?: return null
        val app = appName(from.packageName)
        return Track(
            title = title,
            artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST).orEmpty(),
            app = app,
            playing = isPlaying(from),
            art = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON),
            progress = progress(from.playbackState, metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)),
        )
    }

    /** Null for a stream, which has no [length]. */
    private fun progress(state: PlaybackState?, length: Long): Progress? {
        if (state == null || length <= 0 || state.position < 0) return null
        val speed = if (state.state == PlaybackState.STATE_PLAYING) state.playbackSpeed else 0f
        return Progress(state.position, length, state.lastPositionUpdateTime, speed)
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
