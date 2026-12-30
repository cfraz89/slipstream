package io.github.cfraz89.slipstream

import android.util.Log
import java.io.IOException

/** Runs [command] as the shell to its end. */
internal fun shellCommand(vararg command: String) {
    try {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val output = process.inputStream.use { it.readBytes().decodeToString().trim() }
        val status = process.waitFor()
        if (status != 0) Log.w("slipstream", "${command.joinToString(" ")}: $status $output")
    } catch (e: IOException) {
        Log.w("slipstream", "Couldn't run ${command.joinToString(" ")}", e)
    }
}
