package io.github.cfraz89.slipstream

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** A JSON object in a file of its own, as log bundles list the settings, and out of Android's backups. */
class PrivateJson(context: Context, private val name: String) {
    private val file = AtomicFile(File(context.noBackupFilesDir, name))

    /** Empty where there's nothing readable. */
    fun read(): JSONObject = synchronized(LOCK) {
        try {
            if (file.baseFile.exists()) JSONObject(String(file.readFully())) else JSONObject()
        } catch (e: IOException) {
            Log.w(TAG, "$name unreadable", e)
            JSONObject()
        } catch (ignored: JSONException) {
            // Its message quotes the file.
            Log.w(TAG, "$name malformed")
            JSONObject()
        }
    }

    /** Writes the object back if [change] says it changed it. */
    fun edit(change: (JSONObject) -> Boolean) = synchronized(LOCK) {
        val all = read()
        if (change(all)) write(all)
    }

    private fun write(all: JSONObject) {
        try {
            val out = file.startWrite()
            try {
                out.write(all.toString().toByteArray())
                file.finishWrite(out)
            } catch (e: IOException) {
                file.failWrite(out)
                throw e
            }
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't save $name", e)
        }
    }

    private companion object {
        const val TAG = "slipstream"
        val LOCK = Any()
    }
}
