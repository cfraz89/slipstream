package io.github.cfraz89.slipstream

import android.annotation.SuppressLint
import android.graphics.SurfaceTexture
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.github.cfraz89.slipstream.launcher.LauncherPreview
import java.util.concurrent.Executors

/** Slipstream mode's display rendered on the phone. Closes when its app exits. */
class PreviewActivity : ComponentActivity(), ProfileEditor {
    override val editingProfile: String?
        get() = intent.getStringExtra(Profiles.EXTRA_PROFILE)
            ?: intent.getStringExtra(EXTRA_PROFILE_NAME)?.let { name -> Profiles.all(this).firstOrNull { it.name == name }?.id }

    private companion object {
        const val WATCH_MS = 500L
        /** For screenshots: `am start --ei width 1080 --ei height 600 --ef dpi 121.92`. */
        const val EXTRA_WIDTH = "width"
        const val EXTRA_HEIGHT = "height"
        const val EXTRA_DPI = "dpi"
        /** `--es profile Barbie`. */
        const val EXTRA_PROFILE_NAME = "profile"
    }

    /** Defaults to the view's size. */
    private val panel by lazy {
        val w = intent.getIntExtra(EXTRA_WIDTH, 0)
        val h = intent.getIntExtra(EXTRA_HEIGHT, 0)
        if (w > 0 && h > 0) Triple(w, h, intent.getFloatExtra(EXTRA_DPI, 0f)) else null
    }
    private var viewSize = 0 to 0

    private val main = Handler(Looper.getMainLooper())
    private val background = Executors.newSingleThreadExecutor()
    private var output: Surface? = null
    private var relay: Relay? = null
    private var closeDisplay: Runnable? = null
    private var touch: Touch? = null
    /** Distinguishes the app exiting from it not having started. */
    private var seenApp = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (PhoneRemoteActivity.connected) {
            Toast.makeText(this, "Not while the head unit's connected", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        window.setDecorFitsSystemWindows(false)
        LauncherPreview.onExit = { runOnUiThread(::finish) }
        LauncherPreview.profile = Profiles.currentId(this)
        setContent {
            SlipstreamTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                        TopBar("Preview", ::finish)
                        AndroidView(
                            factory = { context ->
                                TextureView(context).apply {
                                    surfaceTextureListener = textureListener
                                    setOnTouchListener { _, event -> touched(event) }
                                }
                            },
                            modifier = panel?.let { (w, h) -> Modifier.fillMaxWidth().aspectRatio(w / h.toFloat()) }
                                ?: Modifier.fillMaxWidth().weight(1f),
                        )
                    }
                }
            }
        }
    }

    private val textureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, viewWidth: Int, viewHeight: Int) {
            viewSize = viewWidth to viewHeight
            val (width, height, dpi) = panel ?: Triple(viewWidth, viewHeight, 0f)
            texture.setDefaultBufferSize(width, height)
            val out = Surface(texture)
            output = out
            val bar = SystemBar.height(this@PreviewActivity, height, dpi)
            val displayHeight = height - bar
            val parts = SystemBar.parts(this@PreviewActivity)
            val status = SystemBar.status(this@PreviewActivity)
            val r = Relay(
                out, width, height, 0, 0, width, displayHeight,
                if (bar == 0) null else SystemBar.render(width, bar, parts, status),
            )
            relay = r
            background.execute {
                val density = ScreenStream.density(this@PreviewActivity, width, displayHeight)
                val close = Variant.openPreview(this@PreviewActivity, width, displayHeight, density, r.start())
                if (close == null) {
                    runOnUiThread {
                        Toast.makeText(this@PreviewActivity, "Slipstream's service isn't running", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                    return@execute
                }
                closeDisplay = close
                val display = Variant.touch(this@PreviewActivity, 0, 0, width, displayHeight)
                touch = if (bar == 0) {
                    display
                } else {
                    SystemBar.touch(
                        display, 0, displayHeight, width, bar, SystemBar.Part.BUTTONS in parts,
                        { Variant.key(this@PreviewActivity, SystemBar.KEYCODE_BACK) },
                        { Variant.goHome(this@PreviewActivity) },
                        { r.bar(SystemBar.render(width, bar, parts, SystemBar.status(this@PreviewActivity), it)) },
                    )
                }
                // Temperature may wait on the network.
                if (bar != 0 && SystemBar.Part.TEMPERATURE in parts) {
                    SystemBar.refreshTemperature(this@PreviewActivity)
                    r.bar(SystemBar.render(width, bar, parts, SystemBar.status(this@PreviewActivity)))
                }
                main.postDelayed(watchApp, WATCH_MS)
            }
        }

        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {}

        /** Not waited on: the relay may be blocked on a frame only this thread delivers. */
        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
            main.removeCallbacks(watchApp)
            touch = null
            // Queued after the open, so a display still opening gets closed too.
            background.execute {
                closeDisplay?.run()
                closeDisplay = null
                relay?.stop()
                relay = null
            }
            output?.release()
            output = null
            return true
        }

        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) {}
    }

    /** The launcher reports its own exit sooner. */
    private val watchApp = object : Runnable {
        override fun run() {
            // A check in flight may return after the preview closed.
            if (isDestroyed || background.isShutdown) return
            background.execute {
                val top = Shell.topPackage()
                main.post {
                    if (isDestroyed) return@post
                    if (top != null) {
                        seenApp = true
                    } else if (seenApp) {
                        finish()
                        return@post
                    }
                    if (closeDisplay != null) main.postDelayed(this, WATCH_MS)
                }
            }
        }
    }

    /** Scaled from the view to the panel. */
    private fun touched(event: MotionEvent): Boolean {
        val t = touch ?: return true
        val (vw, vh) = viewSize
        val sx = panel?.let { it.first / vw.toFloat() } ?: 1f
        val sy = panel?.let { it.second / vh.toFloat() } ?: 1f
        fun send(action: Int, index: Int) =
            t.touch(action, event.getPointerId(index), event.getX(index) * sx, event.getY(index) * sy)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> send(Touch.DOWN, event.actionIndex)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> send(Touch.UP, event.actionIndex)
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) send(Touch.MOVE, i)
            MotionEvent.ACTION_CANCEL -> for (i in 0 until event.pointerCount) send(Touch.UP, i)
        }
        return true
    }

    override fun onDestroy() {
        LauncherPreview.onExit = null
        LauncherPreview.profile = null
        main.removeCallbacks(watchApp)
        background.shutdown()
        super.onDestroy()
    }
}
