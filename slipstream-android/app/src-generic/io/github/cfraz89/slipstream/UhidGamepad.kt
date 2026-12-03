package io.github.cfraz89.slipstream

import android.util.Log
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A 16-button joystick made through /dev/uhid, which the shell may open, for keys injected as its
 * own to come from. Unlike a keyboard, it leaves the on-screen keyboard shown.
 */
class UhidGamepad private constructor(private val file: RandomAccessFile) {
    @Synchronized
    fun close() {
        try {
            file.write(event(UHID_DESTROY).array())
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't destroy the uhid gamepad", e)
        }
        file.close()
    }

    companion object {
        private const val TAG = "slipstream"
        const val BUTTONS = 16

        /** From linux/uhid.h; events are packed, the largest being UHID_CREATE2's. */
        private const val UHID_DESTROY = 1
        private const val UHID_CREATE2 = 11
        private const val EVENT_SIZE = 4 + 128 + 64 + 64 + 2 + 2 + 4 * 4 + 4096
        private const val BUS_VIRTUAL = 0x06
        /** Made-up USB ids; "sl". */
        private const val VENDOR = 0x736c
        private const val PRODUCT = 0x0003

        /** Joystick, buttons 1 to 16 as one 16-bit report. */
        private val DESCRIPTOR = intArrayOf(
            0x05, 0x01, 0x09, 0x04, 0xa1, 0x01,
            0x05, 0x09, 0x19, 0x01, 0x29, BUTTONS,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, BUTTONS, 0x81, 0x02,
            0xc0,
        ).map { it.toByte() }.toByteArray()

        private fun event(type: Int) = ByteBuffer.allocate(EVENT_SIZE).order(ByteOrder.LITTLE_ENDIAN).putInt(type)

        private fun ByteBuffer.putPadded(text: String, size: Int) {
            val bytes = text.toByteArray().copyOf(size - 1)
            put(bytes)
            put(0)
        }

        /** Null if uhid is closed to us. */
        fun create(name: String, phys: String): UhidGamepad? = try {
            val file = RandomAccessFile("/dev/uhid", "rw")
            val event = event(UHID_CREATE2)
            event.putPadded(name, 128)
            event.putPadded(phys, 64)
            event.putPadded("", 64)
            event.putShort(DESCRIPTOR.size.toShort())
            event.putShort(BUS_VIRTUAL.toShort())
            event.putInt(VENDOR)
            event.putInt(PRODUCT)
            event.putInt(1)
            event.putInt(0)
            event.put(DESCRIPTOR)
            file.write(event.array())
            // The kernel queues start and open events; drained so the queue never fills.
            Thread({
                val buffer = ByteArray(EVENT_SIZE)
                try {
                    while (file.read(buffer) > 0) Unit
                } catch (ignored: IOException) {
                }
            }, "slipstream-uhid").apply { isDaemon = true }.start()
            UhidGamepad(file)
        } catch (e: IOException) {
            Log.w(TAG, "No uhid gamepad", e)
            null
        }
    }
}
