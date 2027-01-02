package io.github.cfraz89.slipstream.aa

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.view.KeyEvent
import android.view.Surface
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.Action
import io.github.cfraz89.slipstream.Input
import io.github.cfraz89.slipstream.Presses
import io.github.cfraz89.slipstream.Profiles
import io.github.cfraz89.slipstream.R
import io.github.cfraz89.slipstream.Scheme
import io.github.cfraz89.slipstream.Schemes
import io.github.cfraz89.slipstream.ScreenStream
import io.github.cfraz89.slipstream.Shell
import io.github.cfraz89.slipstream.aa.proto.Control.Service.MediaSinkService.VideoConfiguration
import io.github.cfraz89.slipstream.shared
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.roundToInt

/**
 * Acts as the car to Android Auto's head unit server, decoding its video into the stream and
 * sending input back. The server must be started from AA's developer settings after each boot.
 */
object AndroidAuto {
    private const val PORT = 5277
    private const val CONNECT_TIMEOUT_MS = 800
    private const val RETRY_MS = 2_000L
    private const val HANDSHAKE_WAIT_MS = 3_000L
    /** In tries. */
    private const val LOG_EVERY = 15

    private var running by shared { mutableStateOf(false) }
    @Volatile private var session: AaSession? = null
    private var dialler: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var geometry: AaGeometry? = null
    private var contentWidth = 0
    private var contentHeight = 0

    val active get() = running
    /** Showing Android Auto rather than a notice. */
    val streaming get() = session?.handshook == true

    const val PACKAGE = "com.google.android.projection.gearhead"

    fun settings(): Intent = Intent("$PACKAGE.SETTINGS").setPackage(PACKAGE)

    fun installed(context: Context) = try {
        // Blocking can disable it.
        context.packageManager.getPackageInfo(PACKAGE, PackageManager.MATCH_DISABLED_COMPONENTS)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Not the factory stub, which has no activities. Blocking can disable it. */
    fun usable(context: Context) =
        context.packageManager.resolveActivity(settings(), PackageManager.MATCH_DISABLED_COMPONENTS) != null

    fun enabled(context: Context) = try {
        context.packageManager.getApplicationInfo(PACKAGE, 0).enabled
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /**
     * From the socket table, else the last connection attempt. Never by connecting: an unused
     * connection jams the server until restarted.
     */
    fun serverFound(context: Context): Boolean? {
        Shell.listening(PORT)?.let { return it }
        val prefs = Profiles.global(context)
        return if (prefs.contains(SERVER_FOUND)) prefs.getBoolean(SERVER_FOUND, false) else null
    }

    /** No head unit server on the last attempt of a live session; for the phone remote. */
    var missing by shared { mutableStateOf(false) }
        private set

    private const val SERVER_FOUND = "aa_server_found"

    private fun found(context: Context, found: Boolean) {
        Profiles.global(context).edit().putBoolean(SERVER_FOUND, found).apply()
    }

    /** Reconnects whenever its session ends, until the returned Runnable runs. [crop] gets the picture's share of the frame. */
    @Synchronized
    fun open(context: Context, width: Int, height: Int, target: Surface, crop: (Float, Float) -> Unit): Runnable {
        val g = geometry(context, width, height)
        geometry = g
        val app = context.applicationContext
        wakeLock = app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "slipstream:androidauto").also { it.acquire() }
        @Suppress("DEPRECATION")
        wifiLock = app.getSystemService(WifiManager::class.java)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "slipstream:androidauto").also { it.acquire() }
        running = true
        dialler = Thread({ dial(app, g, target, crop) }, "slipstream-aa-dial").apply { start() }
        AaLog.i("Asking for ${g.frameWidth}x${g.frameHeight}, margins ${g.marginWidth}x${g.marginHeight}, ${g.density}dpi")
        return Runnable { close() }
    }

    @Synchronized
    private fun close() {
        running = false
        dialler?.interrupt()
        dialler = null
        // Dropped mid-handshake, the server jams until restarted.
        session?.awaitHandshake(HANDSHAKE_WAIT_MS)
        session?.stop()
        session = null
        wakeLock?.release()
        wakeLock = null
        wifiLock?.release()
        wifiLock = null
    }

    /** Not the object's lock: close() holds that while a decoder stops. */
    private val surfaceLock = Any()
    private var target: Surface? = null
    /** Drawing claims [target], so a decoder then needs a fresh surface. */
    private var noticeShown = false
    /** The head unit server takes connections but never answers; for the phone remote. */
    var stuck by shared { mutableStateOf(false) }
        private set
    /** Unanswered this long, the server is stuck. */
    private const val STUCK_MS = 10_000L
    private const val CHANNEL = "androidauto"
    private const val STUCK_ID = 7

    /** Restarts a stuck server's app once, leaving the server for the user to start. */
    private fun silent(context: Context, silentMs: Long): Boolean {
        if (silentMs < STUCK_MS || stuck) return true
        stuck = true
        AaLog.w("Android Auto's head unit server isn't answering; restarting Android Auto")
        if (Shell.forceStop(PACKAGE)) {
            notice(context, R.string.aa_stuck_restarted, R.string.aa_stuck_restarted_steps)
            notifyStuck(context, R.string.aa_start_server)
        } else {
            notice(context, R.string.aa_stuck, R.string.aa_stuck_steps)
            notifyStuck(context, R.string.aa_restart_server)
        }
        return true
    }

    private fun dial(context: Context, g: AaGeometry, initial: Surface, crop: (Float, Float) -> Unit) {
        synchronized(surfaceLock) {
            target = initial
            noticeShown = false
        }
        var tries = 0
        try {
            while (running) {
                if (session == null) {
                    val socket = Socket()
                    try {
                        socket.connect(InetSocketAddress("127.0.0.1", PORT), CONNECT_TIMEOUT_MS)
                        AaLog.i("Connected to Android Auto's head unit server")
                        tries = 0
                        found(context, true)
                        missing = false
                    } catch (e: IOException) {
                        socket.close()
                        found(context, false)
                        missing = true
                        if (stuck) {
                            notice(context, R.string.aa_stuck_restarted, R.string.aa_stuck_restarted_steps)
                        } else {
                            notice(context, R.string.aa_not_ready, R.string.aa_not_ready_steps)
                        }
                        if (tries++ % LOG_EVERY == 0) {
                            AaLog.w(
                                "No head unit server on :$PORT; in Android Auto's settings tap Version " +
                                    "10 times, then ⋮ → Start head unit server",
                            )
                        }
                        Thread.sleep(RETRY_MS)
                        continue
                    }
                    try {
                        start(context, socket, g, crop)
                    } catch (e: Exception) {
                        AaLog.e("Couldn't start a session", e)
                        socket.close()
                    }
                } else if (stuck && session?.handshook == true) {
                    context.getSystemService(NotificationManager::class.java).cancel(STUCK_ID)
                    stuck = false
                }
                Thread.sleep(RETRY_MS)
            }
        } catch (ignored: InterruptedException) {
        }
        context.getSystemService(NotificationManager::class.java).cancel(STUCK_ID)
        stuck = false
        missing = false
    }

    /** Draws once per heading, so a retry loop doesn't redraw it every pass. */
    private var noticeHeading: Int? = null

    private fun notice(context: Context, @StringRes heading: Int, @StringRes steps: Int) {
        synchronized(surfaceLock) {
            if (noticeShown && noticeHeading == heading) return
            val t = target ?: return
            if (showNotice(t, context.getString(heading), context.getString(steps))) {
                noticeShown = true
                noticeHeading = heading
            }
        }
    }

    /** For the decoder's first frame: a fresh surface if a notice claimed the last one. */
    private fun decoderSurface(): Surface? = synchronized(surfaceLock) {
        if (noticeShown) {
            ScreenStream.current?.newInputSurface()?.let { target = it }
            noticeShown = false
            noticeHeading = null
        }
        target
    }

    private fun notifyStuck(context: Context, @StringRes text: Int) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.android_auto), NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            context, 0, settings().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        manager.notify(
            STUCK_ID,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_sl_notify)
                .setContentTitle(context.getString(R.string.aa_stuck))
                .setContentText(context.getString(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }

    /** Explains a missing or stuck server on the device, which would otherwise show black. */
    private fun showNotice(target: Surface, headingText: String, stepsText: String): Boolean {
        val canvas = try {
            target.lockCanvas(null)
        } catch (e: Exception) {
            AaLog.w("Couldn't show the notice: $e")
            return false
        }
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        canvas.drawColor(Color.rgb(0x11, 0x13, 0x18))
        val title = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0xe2, 0xe2, 0xe9)
            textSize = minOf(width, height) * 0.065f
            typeface = Typeface.DEFAULT_BOLD
        }
        val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0xc3, 0xc6, 0xcf)
            textSize = minOf(width, height) * 0.042f
        }
        val margin = width * 0.1f
        val textWidth = (width - margin * 2).toInt()
        fun layout(text: String, paint: TextPaint) =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 1.2f)
                .build()
        val heading = layout(headingText, title)
        val steps = layout(stepsText, body)
        val gap = title.textSize
        var y = (height - heading.height - gap - steps.height) / 2
        canvas.save()
        canvas.translate(margin, y)
        heading.draw(canvas)
        canvas.restore()
        y += heading.height + gap
        canvas.save()
        canvas.translate(margin, y)
        steps.draw(canvas)
        canvas.restore()
        target.unlockCanvasAndPost(canvas)
        return true
    }

    @Synchronized
    private fun start(context: Context, socket: Socket, g: AaGeometry, crop: (Float, Float) -> Unit) {
        if (!running) {
            socket.close()
            return
        }
        val decoder = VideoDecoder(::decoderSurface, g.frameWidth, g.frameHeight)
        lateinit var started: AaSession
        // Outside the lock: close() holds it while ending a session.
        started = AaSession(AapLink(socket, context), decoder, g, { silentMs -> silent(context, silentMs) }) {
            if (session === started) session = null
        }
        session = started
        crop(contentWidth.toFloat() / g.frameWidth, contentHeight.toFloat() / g.frameHeight)
        started.start()
    }

    /** The coded frame, the margins that crop it to the view's shape, and the device's density in frame pixels. */
    private fun geometry(context: Context, width: Int, height: Int): AaGeometry {
        val picture = AaPicture.of(width, height)
        contentWidth = picture.width
        contentHeight = picture.height
        return AaGeometry(
            if (picture.portrait) VideoConfiguration.VideoCodecResolutionType._720x1280 else VideoConfiguration.VideoCodecResolutionType._1280x720,
            picture.frameWidth, picture.frameHeight,
            picture.frameWidth - picture.width, picture.frameHeight - picture.height,
            picture.density(ScreenStream.density(context)),
        )
    }

    /** Android Auto takes touches relative to the content, excluding margins. False without a session. */
    fun touch(action: Int, pointer: Int, panelX: Float, panelY: Float, viewX: Int, viewY: Int, viewWidth: Int, viewHeight: Int): Boolean {
        val s = session ?: return false
        val x = ((panelX - viewX) * contentWidth / viewWidth).roundToInt()
        val y = ((panelY - viewY) * contentHeight / viewHeight).roundToInt()
        // A preview's touches come on the main thread, which may not use the network.
        keys.post { s.touch(action, pointer, x.coerceIn(0, contentWidth - 1), y.coerceIn(0, contentHeight - 1)) }
        return true
    }

    /** Serialises keys for [presses], and touches. */
    private val keys = Handler(HandlerThread("slipstream-aa-keys").apply { start() }.looper)
    private val presses = Presses(keys) { action, down -> perform(action, down) }
    /** For [presses]; set before each press. */
    private var audio: AudioManager? = null

    /** In the default mode, as there's no dash to change it from. */
    fun key(context: Context, code: Int, down: Boolean) {
        keys.post {
            audio = context.getSystemService(AudioManager::class.java)
            val input = Input.of(code)
            if (input == null) session?.key(code, down) else presses.press(Schemes.active(context).default, input, down)
        }
    }

    /** Always [Scheme.DPAD]. */
    fun remote(code: Int, down: Boolean) {
        keys.post {
            val input = Input.of(code)
            if (input == null) session?.key(code, down) else perform(Scheme.DPAD.action(input), down)
        }
    }

    private fun perform(action: Action, down: Boolean) {
        val s = session ?: return
        val mapped = when (action) {
            // Not rotary: declaring one moves Android Auto's rail to the bottom.
            Action.NEXT -> KeyEvent.KEYCODE_DPAD_DOWN
            Action.PREVIOUS -> KeyEvent.KEYCODE_DPAD_UP
            Action.DASH -> KeyEvent.KEYCODE_HOME
            Action.VOICE -> KeyEvent.KEYCODE_SEARCH
            else -> action.key ?: return
        }
        if (mapped in AaSession.KEYCODES) s.key(mapped, down) else onPhone(mapped, down)
    }

    /** Android Auto takes few keys; the phone takes those for sound itself. */
    private fun onPhone(code: Int, down: Boolean) {
        val adjust = when (code) {
            KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
            KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
            KeyEvent.KEYCODE_VOLUME_MUTE -> AudioManager.ADJUST_TOGGLE_MUTE
            else -> null
        }
        when {
            adjust != null -> if (down) audio?.adjustVolume(adjust, AudioManager.FLAG_SHOW_UI)
            KeyEvent.isMediaSessionKey(code) ->
                audio?.dispatchMediaKeyEvent(KeyEvent(if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code))
        }
    }
}
