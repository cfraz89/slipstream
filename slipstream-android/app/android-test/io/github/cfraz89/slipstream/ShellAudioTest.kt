package io.github.cfraz89.slipstream

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** The shell server's capture of a tone this process plays. */
@RunWith(AndroidJUnit4::class)
class ShellAudioTest {
    private val phone = HomeDisplay()
    private var tone: AudioTrack? = null
    private var pipe: ParcelFileDescriptor? = null

    @Before
    fun start() = phone.startServer()

    @After
    fun stop() {
        tone?.release()
        pipe?.close()
    }

    @Test
    fun mediaIsFullLevelAtAnyPhoneVolume() {
        capture(AudioAttributes.USAGE_MEDIA)
        assertEquals("at first", LEVEL, peak(), TOLERANCE)
        press(KeyEvent.KEYCODE_VOLUME_DOWN, VOLUME_STEPS)
        // Android mutes the player itself at 0.
        press(KeyEvent.KEYCODE_VOLUME_UP, 1)
        assertEquals("lowest", LEVEL, peak(), TOLERANCE)
        press(KeyEvent.KEYCODE_VOLUME_UP, VOLUME_STEPS)
        assertEquals("highest", LEVEL, peak(), TOLERANCE)
    }

    @Test
    fun alarmsStayOnThePhone() {
        capture(AudioAttributes.USAGE_ALARM)
        assertEquals(0.0, peak(), TOLERANCE)
    }

    @Test
    fun aNewCaptureTakesOverWhatsPlaying() {
        play(AudioAttributes.USAGE_MEDIA)
        repeat(3) {
            open()
            assertEquals("capture $it", LEVEL, peak(), TOLERANCE)
        }
    }

    private fun capture(usage: Int) {
        open()
        play(usage)
    }

    private fun open() {
        val last = pipe
        pipe = Shell.captureAudio(RATE, 2)
        last?.close()
        assertNotNull("captures", pipe)
    }

    private fun play(usage: Int) {
        val wave = ShortArray(RATE) { (LEVEL * sin(2 * PI * 440 * it / RATE)).toInt().toShort() }
        tone = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).build())
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(RATE * 2)
            .build()
            .apply {
                write(wave, 0, wave.size)
                setLoopPoints(0, wave.size, -1)
                play()
            }
    }

    private fun press(key: Int, times: Int) {
        phone.sh("input keyevent" + " $key".repeat(times))
    }

    /** Over a second, once what was buffered before it has gone. */
    private fun peak(): Double {
        val input = DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(pipe!!.dup()))
        val second = ByteArray(RATE * 2 * 2)
        repeat(2) { input.readFully(second) }
        val samples = ShortArray(RATE * 2)
        ByteBuffer.wrap(second).order(ByteOrder.nativeOrder()).asShortBuffer().get(samples)
        return samples.maxOf { abs(it.toInt()) }.toDouble()
    }

    private companion object {
        const val RATE = 48_000
        const val LEVEL = 20_000.0
        const val TOLERANCE = 200.0
        const val VOLUME_STEPS = 30
    }
}
