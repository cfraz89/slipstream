package io.github.cfraz89.slipstream

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.ParcelFileDescriptor
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.DataInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** The shell server's capture of a tone this process plays. */
@RunWith(AndroidJUnit4::class)
class ShellAudioTest {
    private val phone = HomeDisplay()
    private var tone: AudioTrack? = null
    private var pipe: ParcelFileDescriptor? = null
    private var session: MediaSession? = null
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Before
    fun start() = phone.startServer()

    @After
    fun stop() {
        tone?.release()
        session?.release()
        pipe?.close()
        press(KeyEvent.KEYCODE_VOLUME_UP, VOLUME_STEPS / 4)
    }

    @Test
    fun mediaIsFullLevelAtAnyPhoneVolume() {
        capture(AudioAttributes.USAGE_MEDIA)
        assertEquals("at first", LEVEL, peak(), TOLERANCE)
        press(KeyEvent.KEYCODE_VOLUME_DOWN, VOLUME_STEPS)
        assertEquals("lowest", LEVEL, peak(), TOLERANCE)
        press(KeyEvent.KEYCODE_VOLUME_UP, VOLUME_STEPS)
        assertEquals("highest", LEVEL, peak(), TOLERANCE)
    }

    @Test
    fun aSilencedPhoneIsHeardThenSilentAgain() {
        press(KeyEvent.KEYCODE_VOLUME_DOWN, VOLUME_STEPS)
        phone.waitFor("silent") { volume() == 0 }
        capture(AudioAttributes.USAGE_MEDIA)
        assertEquals(LEVEL, peak(), TOLERANCE)
        Shell.releaseAudio()
        phone.waitFor("silent again") { volume() == 0 }
    }

    @Test
    fun losingTheReaderPausesThePlayer() {
        val paused = player()
        capture(AudioAttributes.USAGE_MEDIA)
        peak()
        pipe?.close()
        assertTrue("paused", paused.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun releasingLeavesThePlayerPlaying() {
        val paused = player()
        capture(AudioAttributes.USAGE_MEDIA)
        peak()
        Shell.releaseAudio()
        pipe?.close()
        assertFalse("paused", paused.await(3, TimeUnit.SECONDS))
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

    /** Takes the media keys, and counts down once told to pause. */
    private fun player(): CountDownLatch {
        val paused = CountDownLatch(1)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            session = MediaSession(context, "ShellAudioTest").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPause() {
                        tone?.pause()
                        paused.countDown()
                    }
                })
                setPlaybackState(
                    PlaybackState.Builder().setActions(PlaybackState.ACTION_PAUSE)
                        .setState(PlaybackState.STATE_PLAYING, 0, 1f).build(),
                )
                isActive = true
            }
        }
        return paused
    }

    private fun volume() =
        context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_MUSIC)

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
        val second = ByteArray(RATE * 2 * 2)
        DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(pipe!!.dup())).use { input ->
            repeat(2) { input.readFully(second) }
        }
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
