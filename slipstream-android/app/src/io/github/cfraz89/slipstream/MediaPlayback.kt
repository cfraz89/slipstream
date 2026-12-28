package io.github.cfraz89.slipstream

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.SystemClock
import android.view.KeyEvent

/** Watches whether the phone is playing anything the device's speakers should carry. */
internal class MediaPlayback(
    context: Context,
    private val handler: Handler,
    private val changed: (Boolean) -> Unit,
) {
    private val audio = context.getSystemService(AudioManager::class.java)

    private val callback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) =
            changed(carried(configs))
    }

    fun start() {
        audio.registerAudioPlaybackCallback(callback, handler)
        changed(playing(audio))
    }

    fun stop() = audio.unregisterAudioPlaybackCallback(callback)

    /** To whichever app has the media keys. */
    fun press(play: Boolean) {
        val code = if (play) KeyEvent.KEYCODE_MEDIA_PLAY else KeyEvent.KEYCODE_MEDIA_PAUSE
        val now = SystemClock.uptimeMillis()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            audio.dispatchMediaKeyEvent(KeyEvent(now, now, action, code, 0))
        }
    }

    companion object {
        fun playing(audio: AudioManager) = carried(audio.activePlaybackConfigurations)

        private fun carried(configs: List<AudioPlaybackConfiguration>) =
            configs.any { carried(it.audioAttributes.usage) }

        /** Not calls, or the phone's rings, alarms and clicks. */
        val CARRIED = setOf(
            AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN,
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, AudioAttributes.USAGE_ASSISTANT,
        )

        fun carried(usage: Int) = usage in CARRIED
    }
}
