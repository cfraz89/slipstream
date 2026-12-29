package io.github.cfraz89.slipstream.launcher

import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.WallpaperManager
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.ComponentActivity
import androidx.activity.ComponentDialog
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import io.github.cfraz89.slipstream.DrawableImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.roundToInt

/** The wallpaper under the device's apps, and the windows over them: the bars, the dash and the mode pill. */
class HomeActivity : ComponentActivity() {

    private companion object {
        const val TAG = "slipstream"
        /** For Slipstream's preview. */
        const val EXTRA_EXIT_ON_BACK = "io.github.cfraz89.slipstream.EXIT_ON_BACK"
        const val FLATTEN_MS = 250
        const val MODE_MS = 1_800L
        const val MODE_OUT_MS = 400L
        /** The dash's shade over an app, over one the system can't blur, and over the wallpaper. */
        const val SHADE = 0.75f
        const val SHADE_UNBLURRED = 0.88f
        const val SHADE_HOME = 0.4f
        /** A bar's over an app: its text keeps 5:1 contrast over white. */
        const val SHADE_BAR = 0.7f
        val PILL_WIDTH = 560.dp
        val PILL_HEIGHT = 132.dp
    }

    /** Home is the stack's root. */
    private val swallowBack = OnBackInvokedCallback { }

    private val leavePreview = OnBackInvokedCallback {
        LauncherPreview.onExit?.invoke()
        finish()
    }

    private lateinit var nowPlaying: NowPlaying

    private var shownWallpaper by mutableStateOf<Drawable?>(null)
    /** Whether the window's opening animation has finished. */
    private var entered by mutableStateOf(false)
    private var dashDrawn by mutableStateOf(false)
    private var wallpaperSize = IntSize.Zero
    private var loadedWallpaper: String? = null
    private var wallpaperGeneration = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        splashScreen.setOnExitAnimationListener { it.remove() }
        // Previews show the settled screen.
        if (LauncherPreview.profile != null && Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        }
        window.setDecorFitsSystemWindows(false)
        nowPlaying = NowPlaying(this)
        HomeDash.host = this
        HomeDash.nowPlaying = nowPlaying
        HomeDash.openNotification = ::open
        // On the phone, back behaves normally.
        if (!SystemBars.onPhone(this)) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                if (intent.getBooleanExtra(EXTRA_EXIT_ON_BACK, false)) leavePreview else swallowBack,
            )
        }
        WallpaperManager.getInstance(this)
            .addOnColorsChangedListener(wallpaperChanged, Handler(mainLooper))
        Wallpapers.watch(this)
        Wallpapers.listeners += wallpaperChosen

        // Its states must predate the composition's first snapshot.
        HomeBars.current
        setContent { LauncherTheme { Home() } }
    }

    override fun onEnterAnimationComplete() {
        super.onEnterAnimationComplete()
        entered = true
    }

    override fun onDestroy() {
        WallpaperManager.getInstance(this).removeOnColorsChangedListener(wallpaperChanged)
        Wallpapers.listeners -= wallpaperChosen
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(swallowBack)
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(leavePreview)
        nowPlaying.stop()
        // The next one may be up already.
        if (HomeDash.host === this) {
            HomeDash.host = null
            HomeDash.nowPlaying = null
            HomeDash.openNotification = {}
        }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        SystemBars.hide(this)
        loadWallpaper()
    }

    /** Needs the laid-out size. Reloads only when the choice, wallpaper or size changes. */
    private fun loadWallpaper() {
        val (width, height) = wallpaperSize
        if (width == 0 || height == 0) return
        val key = "${Wallpapers.stamp(this)} ${width}x$height $wallpaperGeneration"
        if (key == loadedWallpaper) return
        loadedWallpaper = key
        // Fetching through the shell server can take a second.
        Wallpapers.cached(key)?.let {
            shownWallpaper = it
            return
        }
        Thread({
            val drawable = Wallpapers.load(this, width, height)
            Wallpapers.keep(key, drawable)
            runOnUiThread {
                if (!isDestroyed && key == loadedWallpaper) shownWallpaper = drawable
            }
        }, "slipstream-wallpaper").start()
    }

    private val wallpaperChanged = WallpaperManager.OnColorsChangedListener { _, _ ->
        runOnUiThread {
            wallpaperGeneration++
            if (!isDestroyed) loadWallpaper()
        }
    }

    private val wallpaperChosen = {
        runOnUiThread { if (!isDestroyed) loadWallpaper() }
    }

    /** On the display home is on. */
    private fun open(note: Note) {
        val intent = note.open ?: return
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId)
        if (Build.VERSION.SDK_INT >= 34) {
            options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        runCatching { intent.send(this, 0, null, null, null, null, options.toBundle()) }
            .onSuccess { Notifications.opened(note) }
            .onFailure { Log.w(TAG, "Couldn't open ${note.key}", it) }
    }

    @Composable
    private fun Home() {
        val bars = HomeBars.current?.takeIf { it.displayId == display.displayId }
        LaunchedEffect(shownWallpaper, entered, dashDrawn) {
            if (shownWallpaper == null || !entered || !dashDrawn) return@LaunchedEffect
            // The frame after next has the wallpaper on screen.
            withFrameNanos {}
            withFrameNanos {}
            LauncherPreview.profile?.let { id -> LauncherPreview.drawn.forEach { it(id) } }
        }
        Backdrop(Modifier.fillMaxSize())
        if (bars != null) {
            val density = LocalDensity.current
            DisposableEffect(bars, density) {
                // Home isn't laid out for a new device while an app covers it.
                val screen = Rect(0, 0, bars.view.width(), bars.view.height())
                val radius = resources.getDimensionPixelSize(R.dimen.blur_radius)
                // Windows stack in the order they're shown: the status bar stays over the dash.
                val windows = listOf(dash(bars, screen, radius)) + bars.panels.map { floating(it, radius) } + modePill(bars, screen)
                onDispose { windows.forEach { close -> close() } }
            }
        }
    }

    /** The wallpaper, dimmed. */
    @Composable
    private fun Backdrop(modifier: Modifier) {
        Box(modifier.background(Palette.background)) {
            DrawableImage(
                shownWallpaper,
                Modifier.matchParentSize().onGloballyPositioned {
                    if (it.size != wallpaperSize) {
                        wallpaperSize = it.size
                        loadWallpaper()
                    }
                },
                crop = true,
            )
            Box(
                Modifier.matchParentSize().background(
                    if (LocalDark.current) {
                        Brush.verticalGradient(0f to Color(0x66000000), 0.5f to Color(0x73000000), 1f to Color(0xBF000000))
                    } else {
                        // More of it, as the text over it is dark and wallpapers may be too.
                        Palette.background.let { Brush.verticalGradient(0f to it.copy(alpha = 0.55f), 0.5f to it.copy(alpha = 0.6f), 1f to it.copy(alpha = 0.8f)) }
                    },
                ),
            )
        }
    }

    /** Over everything on the display while [HomeDash.isOpen]. Returns what closes its window. */
    private fun dash(bars: HomeBars.Bars, screen: Rect, blur: Int): () -> Unit {
        val background = GradientDrawable()
        val dialog = panelDialog(background)
        val top = (bars.dashTop / resources.displayMetrics.density).dp
        dialog.setContentView(
            ComposeView(dialog.context).apply {
                setContent {
                    LauncherTheme {
                        val entry = remember { Animatable(0f) }
                        val open = HomeDash.isOpen
                        LaunchedEffect(open) {
                            if (open) {
                                nowPlaying.start()
                                HomeDash.loadApps(this@HomeActivity)
                                dialog.showIfDisplayed()
                                if (LauncherPreview.profile != null) entry.snapTo(1f)
                                entry.animateTo(1f, dashMotion.defaultSpatialSpec())
                                dashDrawn = true
                            } else {
                                entry.animateTo(0f, dashMotion.defaultEffectsSpec())
                                dialog.hide()
                                nowPlaying.stop()
                            }
                        }
                        val shade = Palette.background.toArgb()
                        LaunchedEffect(shade) {
                            snapshotFlow { entry.value.coerceIn(0f, 1f) to HomeDash.covered }.collect { (shown, covered) ->
                                val dim = when {
                                    !covered -> SHADE_HOME
                                    windowManager.isCrossWindowBlurEnabled -> SHADE
                                    else -> SHADE_UNBLURRED
                                }
                                dialog.shade(background, shade, (dim * shown * 255).roundToInt())
                                dialog.window?.setBackgroundBlurRadius((blur * shown).roundToInt())
                            }
                        }
                        DashPanel(bars.dock, top, remember { Entry({ entry.value }, { entry.isRunning }) })
                    }
                }
            },
        )
        // Setting the content resets it.
        dialog.place(screen)
        dialog.showIfDisplayed()
        return dialog::dismiss
    }

    /** Names [HomeDash.mode] for a moment. Returns what closes its window. */
    private fun modePill(bars: HomeBars.Bars, screen: Rect): () -> Unit {
        val dialog = panelDialog(GradientDrawable())
        val density = resources.displayMetrics.density
        val width = minOf((PILL_WIDTH.value * density).roundToInt(), screen.width())
        val height = (PILL_HEIGHT.value * density).roundToInt()
        val bottom = screen.bottom - bars.insets.bottom - height / 4
        dialog.setContentView(
            ComposeView(dialog.context).apply {
                setContent {
                    LauncherTheme {
                        val mode = HomeDash.mode
                        LaunchedEffect(mode) {
                            if (mode == null) {
                                // Gone once faded out, as it takes the touches under it.
                                delay(MODE_OUT_MS)
                                dialog.hide()
                                return@LaunchedEffect
                            }
                            dialog.showIfDisplayed()
                            delay(MODE_MS)
                            if (HomeDash.mode === mode) HomeDash.mode = null
                        }
                        ModePill(mode)
                    }
                }
            },
        )
        dialog.place(Rect((screen.width() - width) / 2, bottom - height, (screen.width() + width) / 2, bottom))
        dialog.showIfDisplayed()
        return dialog::dismiss
    }

    /** The system blurs what's under it; keys stay with the apps. Returns what closes it. */
    private fun floating(panel: HomeBars.Panel, blur: Int): () -> Unit {
        val background = GradientDrawable()
        val dialog = panelDialog(background)
        // Padded to keep the content on [panel.rect] as the window grows to [panel.flat].
        val content = ComposeView(dialog.context)
        val frame = FrameLayout(dialog.context).apply { addView(content) }
        dialog.setContentView(frame)
        val flat = panel.flat
        var tint = panel.tint.of(resources.configuration.isNightModeActive)
        var shape = if (panel.flattened.value) 1f else 0f
        var collapse = if (panel.collapsed.value) 1f else 0f
        var presence = if (panel.hidden.value) 0f else 1f
        var blurs = windowManager.isCrossWindowBlurEnabled
        fun place() {
            val expanded = if (flat == null) panel.rect else interpolate(panel.rect, flat, shape)
            background.cornerRadius = panel.corner * (1 - shape) * (1 - collapse)
            // An app shows through only blurred, and around the grip.
            val overApp = if (blurs && !panel.solid) (SHADE_BAR * 255).roundToInt() else 255
            val alpha = lerp(0, lerp(lerp(android.graphics.Color.alpha(tint), overApp, shape), 0, collapse), presence)
            dialog.shade(background, tint, alpha)
            frame.alpha = abs(2f * collapse - 1f) * presence
            dialog.window?.setBackgroundBlurRadius(if (collapse > 0) 0 else lerp(0, blur, presence))
            val inset = 1f - collapse
            frame.setPadding(
                ((panel.rect.left - expanded.left) * inset).roundToInt(), ((panel.rect.top - expanded.top) * inset).roundToInt(),
                ((expanded.right - panel.rect.right) * inset).roundToInt(), ((expanded.bottom - panel.rect.bottom) * inset).roundToInt(),
            )
            dialog.place(panel.grip?.let { interpolate(expanded, it, collapse) } ?: expanded)
        }
        content.setContent {
            val themed = panel.tint.of(isSystemInDarkTheme())
            LaunchedEffect(themed) {
                tint = themed
                place()
            }
            val hidden = panel.hidden.value
            val fade = remember { Animatable(presence) }
            LaunchedEffect(hidden) {
                if (!hidden) dialog.showIfDisplayed()
                val spec = dashMotion.run { if (hidden) fastEffectsSpec<Float>() else defaultEffectsSpec() }
                fade.animateTo(if (hidden) 0f else 1f, spec) {
                    presence = value.coerceIn(0f, 1f)
                    place()
                }
                // Gone once faded out, as it takes the touches under it.
                if (hidden) dialog.hide()
            }
            if (panel.grip == null) {
                panel.content(false)
            } else {
                val motion = remember { MotionScheme.expressive() }
                val progress by animateFloatAsState(
                    if (panel.collapsed.value) 1f else 0f, motion.fastSpatialSpec(), label = "navbar collapse",
                )
                val fraction = progress.coerceIn(0f, 1f)
                SideEffect {
                    if (fraction != collapse) {
                        collapse = fraction
                        place()
                    }
                }
                panel.content(fraction >= 0.5f)
            }
        }
        place()
        dialog.showIfDisplayed()
        // Battery saver turns it off.
        val blurChanged = Consumer<Boolean> {
            blurs = it
            place()
        }
        windowManager.addCrossWindowBlurEnabledListener(mainExecutor, blurChanged)
        var animator: ValueAnimator? = null
        val job = lifecycleScope.launch {
            if (flat != null) snapshotFlow { panel.flattened.value }.collect { flattened ->
                animator?.cancel()
                animator = ValueAnimator.ofFloat(shape, if (flattened) 1f else 0f).apply {
                    duration = FLATTEN_MS.toLong()
                    interpolator = DecelerateInterpolator()
                    addUpdateListener {
                        shape = it.animatedValue as Float
                        place()
                    }
                    start()
                }
            }
        }
        return {
            job.cancel()
            windowManager.removeCrossWindowBlurEnabledListener(blurChanged)
            animator?.cancel()
            dialog.dismiss()
        }
    }

    /** An overlay over apps too, where it's allowed; it takes no keys. */
    private fun panelDialog(background: GradientDrawable) = ComponentDialog(this, R.style.SlipstreamTheme_Panel).apply {
        // A touch lifted outside a dialog cancels it.
        setCancelable(false)
        window?.run {
            if (android.provider.Settings.canDrawOverlays(context)) {
                setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
                // A system one stays while the phone's lock screen hides other apps' overlays.
                attributes = attributes.apply {
                    runCatching {
                        javaClass.getMethod("setSystemApplicationOverlay", Boolean::class.javaPrimitiveType).invoke(this, true)
                    }
                }
            }
            setBackgroundDrawable(background)
            addFlags(
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            )
            setGravity(Gravity.TOP or Gravity.START)
        }
    }

    /** [background] in [color] at [alpha]. A new colour alone doesn't redraw the window. */
    private fun ComponentDialog.shade(background: GradientDrawable, color: Int, alpha: Int) {
        background.setColor((color and 0xffffff) or (alpha shl 24))
        window?.decorView?.invalidate()
    }

    private fun ComponentDialog.place(rect: Rect) {
        window?.attributes = window?.attributes?.apply {
            x = rect.left
            y = rect.top
            width = rect.width()
            height = rect.height()
        }
    }

    /** The display can go before home does. */
    private fun ComponentDialog.showIfDisplayed() = try {
        show()
    } catch (e: WindowManager.InvalidDisplayException) {
        Log.w(TAG, "Panel's display is gone", e)
    }

    private fun interpolate(from: Rect, to: Rect, fraction: Float) = Rect(
        lerp(from.left, to.left, fraction), lerp(from.top, to.top, fraction),
        lerp(from.right, to.right, fraction), lerp(from.bottom, to.bottom, fraction),
    )

    private fun lerp(from: Int, to: Int, f: Float) = from + ((to - from) * f).roundToInt()
}
