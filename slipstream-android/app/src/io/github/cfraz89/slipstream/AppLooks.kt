package io.github.cfraz89.slipstream

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.File
import java.io.IOException

/** How apps last looked on the device's display, kept between sessions. Blocks. */
object AppLooks {
    private const val TAG = "slipstream"
    private const val QUALITY = 80

    private fun folder(context: Context) = File(context.noBackupFilesDir, "looks")

    private fun file(context: Context, app: String) = File(folder(context), "$app.webp")

    /** From the display, else kept, else the phone's recents. */
    fun of(context: Context, app: String): Bitmap? =
        Shell.snapshot(app) ?: BitmapFactory.decodeFile(file(context, app).path) ?: Shell.phoneSnapshot(app)

    fun keep(context: Context, app: String) {
        Shell.snapshot(app)?.let { save(context, app, it) }
    }

    fun save(context: Context, app: String, look: Bitmap) {
        // Compressing needs its pixels off the GPU.
        val pixels = look.copy(Bitmap.Config.ARGB_8888, false) ?: return
        val file = file(context, app)
        try {
            folder(context).mkdirs()
            val part = File(file.path + ".part")
            part.outputStream().use { pixels.compress(Bitmap.CompressFormat.WEBP_LOSSY, QUALITY, it) }
            part.renameTo(file)
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't keep $app's look", e)
        }
    }

    /** Drops all but [apps]'. */
    fun retain(context: Context, apps: Set<String>) {
        folder(context).listFiles().orEmpty().filter { it.nameWithoutExtension !in apps }.forEach { it.delete() }
    }
}
