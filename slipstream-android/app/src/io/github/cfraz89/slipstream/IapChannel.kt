package io.github.cfraz89.slipstream

import android.bluetooth.BluetoothSocket
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.SequenceInputStream

/** An iAP channel with a device: one it [opened], or one we dialled and it has spoken on. */
class IapChannel(val socket: BluetoothSocket, val input: InputStream, val opened: Boolean)

/** [input] from its start, once something comes in on it; null if it closes first. Blocks. */
fun spokenOn(input: InputStream): InputStream? = try {
    val first = ByteArray(FIRST_BYTES)
    val n = input.read(first)
    if (n > 0) SequenceInputStream(ByteArrayInputStream(first, 0, n), input) else null
} catch (ignored: IOException) {
    null
}

private const val FIRST_BYTES = 256
