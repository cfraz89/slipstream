package io.github.cfraz89.slipstream

import android.annotation.SuppressLint
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import java.io.IOException
import kotlin.concurrent.thread

/**
 * What the device's speakers carry, captured as shell and streamed into a pipe as PCM16. While it
 * records, Android doesn't play that on the phone. Ends at [release], when another capture starts,
 * or when the reader goes, which pauses what's playing.
 */
object ShellAudio {
    private const val TAG = "slipstream"
    private const val SHELL = "com.android.shell"

    /** For a player to pause before the phone's speaker has its sound back. */
    private const val PAUSE_MS = 1000L

    /** Of 10 ms: how often the volume is looked at. */
    private const val VOLUME_CHUNKS = 50

    private var current: Capture? = null

    private class Capture(private val route: MediaRoute, val record: AudioRecord, val audio: AudioManager) {
        private val volume = MediaVolume(audio)

        @Volatile var running = true
            private set

        @Synchronized
        fun keepAudible() {
            if (running) volume.lift()
        }

        @Synchronized
        fun stop() {
            if (!running) return
            running = false
            volume.restore()
            close(route)
        }
    }

    /** The phone plays its sound itself. */
    @Synchronized
    fun release() {
        current?.stop()
        current = null
    }

    @SuppressLint("MissingPermission") // Shell holds RECORD_AUDIO and CAPTURE_AUDIO_OUTPUT.
    @Synchronized
    fun capture(context: Context, sampleRate: Int, channels: Int): ParcelFileDescriptor? {
        // Before the next route opens: what's playing when a route closes goes to the phone's speaker.
        release()
        val mask = if (channels == 1) AudioFormat.CHANNEL_IN_MONO else AudioFormat.CHANNEL_IN_STEREO
        val shell = object : ContextWrapper(context) {
            override fun getPackageName() = SHELL
            override fun getOpPackageName() = SHELL
            override fun getAttributionSource() =
                AttributionSource.Builder(Process.myUid()).setPackageName(SHELL).build()
        }
        var route: MediaRoute? = null
        var record: AudioRecord? = null
        return try {
            val minimum = AudioRecord.getMinBufferSize(sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
            check(minimum > 0) { "No capture buffer for $sampleRate Hz" }
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(mask)
                .build()
            val routed = MediaRoute(shell, format)
            route = routed
            val opened = routed.record(maxOf(minimum * 2, sampleRate * channels * 2 / 5))
            record = opened
            opened.startRecording()
            check(opened.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Recording didn't start" }
            val (read, write) = ParcelFileDescriptor.createPipe()
            val capture = Capture(routed, opened, shell.getSystemService(AudioManager::class.java))
            current = capture
            thread(name = "slipstream-audio", isDaemon = true) {
                pump(capture, write, sampleRate * channels / 100 * 2)
            }
            Log.i(TAG, "Capturing the phone's audio output")
            read
        } catch (e: IOException) {
            failed(route, record, e)
        } catch (e: RuntimeException) {
            failed(route, record, e)
        }
    }

    private fun failed(route: MediaRoute?, record: AudioRecord?, e: Exception): ParcelFileDescriptor? {
        Log.w(TAG, "Couldn't capture the phone's audio output", e)
        record?.release()
        route?.let(::close)
        return null
    }

    private fun close(route: MediaRoute) = try {
        route.close()
    } catch (e: RuntimeException) {
        Log.w(TAG, "Couldn't give the phone its sound back", e)
        Unit
    }

    private fun pump(capture: Capture, write: ParcelFileDescriptor, chunk: Int) {
        val bytes = ByteArray(chunk)
        try {
            ParcelFileDescriptor.AutoCloseOutputStream(write).use { out ->
                var chunks = 0
                while (capture.running) {
                    if (chunks++ % VOLUME_CHUNKS == 0) capture.keepAudible()
                    val count = capture.record.read(bytes, 0, bytes.size)
                    if (count < 0) {
                        Log.w(TAG, "Audio output capture failed: $count")
                        break
                    }
                    out.write(bytes, 0, count)
                }
            }
        } catch (ignored: IOException) {
            // The device disconnected, or the app died.
            if (capture.running && MediaPlayback.playing(capture.audio)) {
                Log.i(TAG, "Pausing the phone's media")
                shellCommand("cmd", "media_session", "dispatch", "pause")
                Thread.sleep(PAUSE_MS)
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Audio output capture failed", e)
        } finally {
            capture.stop()
            capture.record.release()
            Log.i(TAG, "Audio output capture ended")
        }
    }
}
