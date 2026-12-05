package io.github.cfraz89.slipstream

import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.math.roundToInt

/** One CarPlay session: implements the core's callbacks. */
class Session(
    private val context: Context,
    private val handler: Handler,
    private val socket: BluetoothSocket,
    private val wifi: AccessoryWifi,
    private val status: (String) -> Unit,
    private val streaming: (Boolean) -> Unit,
    private val listener: (Session) -> Unit,
) : Native.Callbacks {
    companion object {
        private const val TAG = "slipstream"

        /** Set while video is up, for settings changes. */
        @Volatile var current: Session? = null
            private set
    }

    /** [startVideo]'s arguments, for rebuilding the stream. */
    private class Video(
        val width: Int, val height: Int, val fps: Int, val viewX: Int, val viewY: Int,
        val viewWidth: Int, val viewHeight: Int, val hevc: Boolean, val dpi: Float,
    )

    @Volatile private var handle = 0L
    private var video: Video? = null
    /** 0 for none. */
    private var bar = 0
    private var stream: ScreenStream? = null
    @Volatile private var touch: Touch? = null
    @Volatile private var headUnit: HeadUnit? = null
    /** Video started at some point. */
    @Volatile var streamed = false
        private set

    /** RFCOMM is relayed through a socket pair: the core needs a plain fd. */
    fun start(name: String?, address: String?, codec: Int) {
        val pair = ParcelFileDescriptor.createSocketPair()
        val ours = pair[0]
        pump("slipstream-iap-rx", socket.inputStream, FileOutputStream(ours.fileDescriptor), ours)
        pump("slipstream-iap-tx", FileInputStream(ours.fileDescriptor), socket.outputStream, ours)
        handle = Native.startSession(this, pair[1].detachFd(), name, address, codec)
    }

    private fun pump(name: String, input: InputStream, out: OutputStream, ours: ParcelFileDescriptor) {
        val thread = Thread({
            val buf = ByteArray(4096)
            try {
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
            } catch (ignored: IOException) {
            }
            Bluetooth.closeQuietly(socket)
            try {
                ours.close()
            } catch (ignored: IOException) {
            }
        }, name)
        thread.isDaemon = true
        thread.start()
    }

    fun stop() {
        Native.stopSession(handle)
    }

    override fun identified(name: String?, model: String?, manufacturer: String?, vehicle: String?) {
        val bluetoothName = try {
            socket.remoteDevice.name
        } catch (e: SecurityException) {
            null
        }
        val unit = HeadUnit(bluetoothName, name, model, manufacturer, vehicle)
        headUnit = unit
        Mappings.identified(context, unit)
        Variant.reportContext(
            "head_unit", mapOf("name" to name, "model" to model, "manufacturer" to manufacturer, "vehicle" to vehicle),
        )
    }

    /** After a mid-session profile switch. */
    fun profileChanged() {
        headUnit?.let { Mappings.identified(context, it) }
        layoutChanged()
    }

    override fun joinWifi(ssid: String, passphrase: String?, bssid: String?) {
        status("Joining $ssid")
        handler.post {
            wifi.join(ssid, passphrase, bssid, object : AccessoryWifi.Result {
                override fun joined(iface: String, mac: String) {
                    status("Starting the stream")
                    Native.wifiJoined(handle, iface, mac)
                    Variant.accessoryWifiJoined(context)
                }

                override fun failed(reason: String) {
                    status("Couldn't join $ssid")
                    Native.wifiJoined(handle, null, reason)
                }
            })
        }
    }

    override fun startVideo(
        width: Int, height: Int, fps: Int, viewX: Int, viewY: Int, viewWidth: Int,
        viewHeight: Int, hevc: Boolean, dpi: Float,
    ) {
        streamed = true
        Log.i(TAG, "Streaming at ${width}x$height, ${dpi.roundToInt()} dpi")
        Variant.reportContext(
            "display",
            mapOf(
                "width" to width, "height" to height, "fps" to fps, "view_x" to viewX, "view_y" to viewY,
                "view_width" to viewWidth, "view_height" to viewHeight, "hevc" to hevc, "dpi" to dpi,
            ),
        )
        val unit = try {
            socket.remoteDevice.name
        } catch (e: SecurityException) {
            null
        } ?: socket.remoteDevice.address
        status("Connected to $unit")
        streaming(true)
        val v = Video(width, height, fps, viewX, viewY, viewWidth, viewHeight, hevc, dpi)
        handler.post {
            video = v
            current = this
            open(v)
        }
    }

    private fun open(v: Video) {
        // The bar takes the bottom of the view from the display.
        bar = SystemBar.height(context, v.viewHeight, v.dpi)
        val displayHeight = v.viewHeight - bar
        touch = touchFor(v, displayHeight)
        val s = ScreenStream(context, handle) { stop() }
        stream = s
        try {
            s.start(v.width, v.height, v.fps, v.viewX, v.viewY, v.viewWidth, displayHeight, bar, v.hevc)
        } catch (e: IOException) {
            Log.e(TAG, "Could not start the screen stream", e)
            stop()
        } catch (e: RuntimeException) {
            Log.e(TAG, "Could not start the screen stream", e)
            stop()
        }
    }

    private fun touchFor(v: Video, displayHeight: Int): Touch {
        val display = Variant.touch(context, v.viewX, v.viewY, v.viewWidth, displayHeight)
        if (bar == 0) return display
        return SystemBar.touch(
            display, v.viewX, v.viewY + displayHeight, v.viewWidth, bar,
            SystemBar.Part.BUTTONS in SystemBar.parts(context),
            { Variant.key(context, SystemBar.KEYCODE_BACK) },
            { Variant.goHome(context) },
            { stream?.showBar(it) },
        )
    }

    /** Rebuilds the stream if the bar appears or disappears, since it resizes the display. */
    fun layoutChanged() {
        handler.post {
            val v = video ?: return@post
            if (SystemBar.height(context, v.viewHeight, v.dpi) == bar) {
                touch = touchFor(v, v.viewHeight - bar)
                stream?.redrawBar()
                stream?.reopen()
                return@post
            }
            stream?.stop()
            stream = null
            open(v)
        }
    }

    fun systemBarChanged() {
        handler.post {
            val v = video ?: return@post
            if (SystemBar.height(context, v.viewHeight, v.dpi) == bar) {
                touch = touchFor(v, v.viewHeight - bar)
                stream?.redrawBar()
                return@post
            }
            stream?.stop()
            stream = null
            open(v)
        }
    }

    override fun requestKeyframe() {
        stream?.requestKeyframe()
    }

    override fun touch(action: Int, pointer: Int, x: Float, y: Float) {
        touch?.touch(action, pointer, x, y)
    }

    override fun key(code: Int, down: Boolean) {
        Variant.switchgear(context, code, down)
    }

    override fun ended(error: String?) {
        Log.i(TAG, "Session ended" + if (error == null) "" else ": $error")
        streaming(false)
        status("Session ended")
        val cleanup = Runnable {
            if (current === this) current = null
            video = null
            stream?.stop()
            stream = null
            touch = null
            wifi.leave()
            Bluetooth.closeQuietly(socket)
            listener(this)
        }
        // The service's thread may already have quit.
        if (!handler.post(cleanup)) cleanup.run()
    }
}
