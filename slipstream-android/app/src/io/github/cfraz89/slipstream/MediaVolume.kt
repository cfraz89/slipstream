package io.github.cfraz89.slipstream

import android.media.AudioManager

/** Keeps the phone's media volume off 0, where Android mutes players, until [restore]. */
internal class MediaVolume(private val audio: AudioManager) {
    private var lifted = false

    fun lift() {
        if (volume() != 0) return
        set(LOWEST)
        lifted = true
    }

    fun restore() {
        if (lifted && volume() == LOWEST) set(0)
        lifted = false
    }

    private fun volume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC)

    private fun set(index: Int) {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        if (volume() == index) return
        // Android 17 ignores the call from the background, but not its shell command.
        shellCommand("cmd", "audio", "set-volume", "${AudioManager.STREAM_MUSIC}", "$index")
    }

    private companion object {
        const val LOWEST = 1
    }
}
