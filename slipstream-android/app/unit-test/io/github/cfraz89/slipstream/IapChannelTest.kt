package io.github.cfraz89.slipstream

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream

class IapChannelTest {
    private val detect = byteArrayOf(0xFF.toByte(), 0x55, 0x02, 0x00, 0xEE.toByte(), 0x10)

    @Test
    fun nothingOfWhatItSaysIsLost() {
        val device = PipedOutputStream()
        val ours = PipedInputStream(device)
        device.write(detect)
        val input = spokenOn(ours)!!
        device.write(1)
        device.close()
        assertArrayEquals(detect + 1, input.readBytes())
    }

    @Test
    fun aChannelClosedWithoutAWordIsntOne() {
        assertNull(spokenOn(ByteArrayInputStream(ByteArray(0))))
        val dropped = object : InputStream() {
            override fun read(): Int = throw IOException("closed")
        }
        assertNull(spokenOn(dropped))
    }
}
