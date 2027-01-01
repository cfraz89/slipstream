package io.github.cfraz89.slipstream

import android.graphics.Rect
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/** One CarPlay session: implements the core's callbacks. */
class Session(
    private val context: Context,
    private val handler: Handler,
    private val channel: IapChannel,
    private val wifi: AccessoryWifi,
    private val status: (Wording) -> Unit,
    private val listener: (Session) -> Unit,
) : Native.Callbacks {
    companion object {
        private const val TAG = "slipstream"
        /** Past the launcher's opening. */
        private const val FIRST_STILL_MS = 3_000L
        private const val STILL_INTERVAL_MS = 15_000L
        /** As offline stills are kept. */
        private const val STILL_SCALE = 0.5f
        /** The core's error when the stream's socket closes, whichever end closed it. */
        private const val SOCKET_CLOSED = "Screen socket closed by accessory"
        /** What Android gives apps for the phone's WiFi address. */
        private const val HIDDEN_MAC = "02:00:00:00:00:00"

        /** Set while video is up, for settings changes. */
        @Volatile var current: Session? = null
            private set
    }

    enum class VideoState { NOT_STARTED, STREAMING, ENDED }

    /** [startVideo]'s arguments, for rebuilding the stream. */
    private data class Video(
        val width: Int, val height: Int, val fps: Int, val viewX: Int, val viewY: Int,
        val viewWidth: Int, val viewHeight: Int, val hevc: Boolean, val dpi: Float,
    )

    private val socket get() = channel.socket
    @Volatile private var handle = 0L
    private var joining: AccessoryWifi.Result? = null
    private var video: Video? = null
    /** [video] as the stream was opened, after [VideoInsets]. */
    private var opened: Video? = null
    private var layout: Navbar.Layout? = null
    private var stream: ScreenStream? = null
    private var audioCapture: ShellAudioCapture? = null
    private val playback = MediaPlayback(context, handler) { Native.mediaPlaying(handle, it) }
    private val settings = Profiles.global(context)
    private val settingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> sendSoundOutput() }
    @Volatile private var touch: Touch? = null
    @Volatile private var identity: DeviceIdentity? = null
    @Volatile var videoState = VideoState.NOT_STARTED
        private set
    val streamed get() = videoState != VideoState.NOT_STARTED
    /** The core's reason it ended; null if it finished cleanly. */
    @Volatile var error: String? = null
        private set
    /** The device ended the stream, as when it's switched off, rather than its WiFi dropping. */
    var closedByDevice = false
        private set
    /** The device failed CarPlay authentication, which another try won't change. */
    @Volatile var unauthenticated = false
        private set
    /** What went wrong, in the user's terms, where known. */
    @Volatile var failure: Wording? = null
        private set

    /** RFCOMM is relayed through a socket pair: the core needs a plain fd. */
    fun start(name: String?, address: String?, codec: Int) {
        val pair = ParcelFileDescriptor.createSocketPair()
        val ours = pair[0]
        pump("slipstream-iap-rx", channel.input, FileOutputStream(ours.fileDescriptor), ours)
        pump("slipstream-iap-tx", FileInputStream(ours.fileDescriptor), socket.outputStream, ours)
        handle = Native.startSession(this, pair[1].detachFd(), name, address, codec)
        settings.registerOnSharedPreferenceChangeListener(settingsChanged)
        sendSoundOutput()
    }

    private fun sendSoundOutput() =
        Native.soundOnPhone(handle, Devices.sound(context, socket.remoteDevice.address) == SoundOutput.PHONE)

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

    override fun identified(
        name: String, model: String?, manufacturer: String?, vehicle: String?, firmware: String?,
        hardware: String?,
    ) {
        val bluetoothName = try {
            socket.remoteDevice.name
        } catch (e: SecurityException) {
            null
        }
        val device = DeviceIdentity(bluetoothName, name, model, manufacturer, vehicle, socket.remoteDevice.address)
        identity = device
        Mappings.identified(context, device)
        val address = socket.remoteDevice.address
        Devices.identified(
            context, address, bluetoothName ?: address, listOfNotNull(name, model, manufacturer, vehicle).joinToString(" "),
        )
        // Sentry's "device" is the phone.
        Reports.context(
            "connected_device",
            mapOf(
                "name" to name, "model" to model, "manufacturer" to manufacturer, "vehicle" to vehicle,
                "firmware" to firmware, "hardware" to hardware,
            ),
        )
    }

    override fun controls(codes: IntArray) {
        Mappings.declared(context, socket.remoteDevice.address, codes)
        Dash.readControls(context)
    }

    override fun takesSound(takes: Boolean) {
        val address = socket.remoteDevice.address
        Devices.edit(context, address, address) { it.copy(takesSound = takes) }
    }

    /** After a mid-session profile switch. */
    fun profileChanged() {
        identity?.let { Mappings.identified(context, it) }
        layoutChanged()
    }

    override fun joinWifi(ssid: String, passphrase: String?, bssid: String?) {
        status(wording(R.string.status_joining, ssid))
        val details = WifiDetails(ssid, passphrase)
        val saved = SavedWifi(context)
        val address = socket.remoteDevice.address
        val result = object : AccessoryWifi.Result {
            override fun joined(iface: String, mac: String?) {
                status(wording(R.string.status_starting_stream))
                // Some devices stream to the placeholder; others hang up, the CFMOTO doing either.
                if (mac == null) failure = wording(R.string.no_wifi_address)
                Native.wifiJoined(handle, iface, mac ?: HIDDEN_MAC)
                ServerStarter.wifiAvailable(context)
                // An early join is only ever the phone's main network.
                if (wifi.primary) saved.save(address, details)
            }

            override fun failed(reason: String) {
                val text = wording(R.string.status_not_joined, ssid)
                status(text)
                failure = text
                Native.wifiJoined(handle, null, reason)
                saved.forget(address)
            }
        }
        handler.post {
            joining = result
            wifi.join(details, bssid, result)
        }
    }

    override fun startAudio(sampleRate: Int, channels: Int) {
        val posted = handler.post {
            if (audioCapture?.running == true) return@post
            audioCapture?.stop()
            val capture = ShellAudioCapture(handle, sampleRate, channels)
            val error = capture.start()
            audioCapture = capture.takeIf { error == null }
            Native.audioCaptureReady(handle, error == null, error)
        }
        if (!posted) Native.audioCaptureReady(handle, false, "Session handler is no longer available")
    }

    override fun stopAudio() {
        val release = Runnable {
            audioCapture?.release()
            audioCapture = null
        }
        if (!handler.post(release)) release.run()
    }

    override fun playMedia(play: Boolean) = playback.press(play)

    override fun startVideo(
        width: Int, height: Int, fps: Int, viewX: Int, viewY: Int, viewWidth: Int,
        viewHeight: Int, hevc: Boolean, dpi: Float,
    ) {
        videoState = VideoState.STREAMING
        Log.i(TAG, "Streaming at ${width}x$height, ${dpi.roundToInt()} dpi")
        Reports.context(
            "display",
            mapOf(
                "width" to width, "height" to height, "fps" to fps, "view_x" to viewX, "view_y" to viewY,
                "view_width" to viewWidth, "view_height" to viewHeight, "hevc" to hevc, "dpi" to dpi,
            ),
        )
        val device = try {
            socket.remoteDevice.name
        } catch (e: SecurityException) {
            null
        } ?: socket.remoteDevice.address
        status(wording(R.string.status_in_use, device))
        val v = Video(width, height, fps, viewX, viewY, viewWidth, viewHeight, hevc, dpi)
        handler.post {
            video = v
            current = this
            playback.start()
            open(v)
        }
    }

    /** [v] with the view the user's [VideoInsets] leave, if any. */
    private fun overridden(v: Video): Video {
        val i = VideoInsets.current(context) ?: return v
        val width = v.width - i.left - i.right
        val height = v.height - i.top - i.bottom
        if (width <= 0 || height <= 0) {
            Log.w(TAG, "Video insets $i leave nothing of ${v.width}x${v.height}; ignoring them")
            return v
        }
        return v.copy(viewX = i.left, viewY = i.top, viewWidth = width, viewHeight = height)
    }

    private fun open(raw: Video) {
        val v = overridden(raw)
        if (v != raw) {
            Log.i(TAG, "Video insets override the view: (${v.viewX},${v.viewY}) ${v.viewWidth}x${v.viewHeight}")
        }
        opened = v
        // For previews at its size.
        val address = socket.remoteDevice.address
        Devices.streamed(context, address, address, v.viewWidth, v.viewHeight)
        handler.removeCallbacks(still)
        handler.postDelayed(still, FIRST_STILL_MS)
        val l = barLayout(v)
        layout = l
        touch = touchFor(l)
        val s = ScreenStream(context, handle) { stop() }
        stream = s
        try {
            s.start(v.width, v.height, v.fps, l, v.hevc)
        } catch (e: IOException) {
            Log.e(TAG, "Could not start the screen stream", e)
            stop()
        } catch (e: RuntimeException) {
            Log.e(TAG, "Could not start the screen stream", e)
            stop()
        }
    }

    private fun barLayout(v: Video) =
        Navbar.layout(context, Rect(v.viewX, v.viewY, v.viewX + v.viewWidth, v.viewY + v.viewHeight))

    private fun touchFor(layout: Navbar.Layout): Touch {
        val d = layout.display
        val display = DeviceDisplay.touch(d.left, d.top, d.width(), d.height())
        if (DeviceDisplay.barsInDisplay || layout.bars.isEmpty()) return display
        val strips = layout.bars.associate { it.kind to Navbar.strip(context, it) }
        // A pointer stays with whichever it went down on, null for the display.
        val on = arrayOfNulls<Navbar.Kind>(16)
        return Touch { action, pointer, x, y ->
            val slot = Math.floorMod(pointer, on.size)
            if (action == Touch.DOWN) on[slot] = strips.entries.firstOrNull { it.value.contains(x.toInt(), y.toInt()) }?.key
            val bar = on[slot]
            if (bar != null) stream?.touchBar(bar, action, pointer, x, y) == true else display.touch(action, pointer, x, y)
        }
    }

    /** Rebuilds the stream if the view or the bar's layout changes, since they resize the display. */
    fun layoutChanged() {
        handler.post {
            val raw = video ?: return@post
            val v = overridden(raw)
            val l = barLayout(v)
            if (v == opened && l == layout) {
                touch = touchFor(l)
                stream?.redrawBars()
                stream?.reopen()
                return@post
            }
            stream?.stop()
            stream = null
            open(raw)
        }
    }

    fun barsChanged() {
        handler.post {
            val raw = video ?: return@post
            val v = overridden(raw)
            val l = barLayout(v)
            if (v == opened && l == layout) {
                touch = touchFor(l)
                stream?.redrawBars()
                return@post
            }
            stream?.stop()
            stream = null
            open(raw)
        }
    }

    /** Keeps the profile's preview still current from the device's screen. */
    private val still = object : Runnable {
        override fun run() {
            val v = opened ?: return
            val key = DisplayStills.key(context, Profiles.currentId(context), v.viewWidth to v.viewHeight)
            stream?.captureScreen(STILL_SCALE) { DisplayStills.live(context, key, it) }
            handler.postDelayed(this, STILL_INTERVAL_MS)
        }
    }

    override fun requestKeyframe() {
        stream?.requestKeyframe()
    }

    override fun touch(action: Int, pointer: Int, x: Float, y: Float) {
        val from = SystemClock.uptimeMillis()
        val delivered = touch?.touch(action, pointer, x, y) == true
        stream?.stats?.touch(action, delivered, from, SystemClock.uptimeMillis())
    }

    override fun key(code: Int, down: Boolean) {
        DeviceDisplay.switchgear(context, code, down)
    }

    override fun authenticationFailed() {
        unauthenticated = true
    }

    override fun ended(error: String?) {
        Log.i(TAG, "Session ended" + if (error == null) "" else ": $error")
        this.error = error
        if (streamed) videoState = VideoState.ENDED
        status(wording(R.string.status_ended))
        val cleanup = Runnable {
            settings.unregisterOnSharedPreferenceChangeListener(settingsChanged)
            playback.stop()
            audioCapture?.stop()
            audioCapture = null
            if (current === this) current = null
            handler.removeCallbacks(still)
            video = null
            opened = null
            stream?.stop()
            stream = null
            touch = null
            closedByDevice = error == SOCKET_CLOSED && wifi.connected
            joining?.let(wifi::leave)
            Bluetooth.closeQuietly(socket)
            thread(name = "slipstream-theme") { PhoneTheme.giveBack(context) }
            listener(this)
        }
        // The service's thread may already have quit.
        if (!handler.post(cleanup)) cleanup.run()
    }
}
