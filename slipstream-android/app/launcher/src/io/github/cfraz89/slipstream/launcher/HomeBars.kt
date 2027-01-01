package io.github.cfraz89.slipstream.launcher

import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect as Bounds
import io.github.cfraz89.slipstream.shared

/** An edge of the display. */
enum class Side {
    LEFT, TOP, RIGHT, BOTTOM;

    /** What's along it runs down the display. */
    val vertical get() = this == LEFT || this == RIGHT
}

/** Supplied by the app: bars home floats over its edges on one display; main thread. */
object HomeBars {
    /** A bar's background, by theme. */
    data class Tint(val dark: Int, val light: Int) {
        fun of(dark: Boolean) = if (dark) this.dark else light
    }

    /**
     * A bar in a window of its own over home and its apps, blurring what's under it; [rect] and
     * [corner] in px. While [flattened], it fills [flat] instead, square, and opaque if
     * [solid]: apps draw under the top and bottom bars, but few under one at the side. While [collapsed], it shrinks to [grip]. While [hidden], it's gone.
     */
    class Panel(
        val rect: Rect,
        val corner: Float,
        val tint: Tint,
        val flat: Rect? = null,
        val solid: Boolean = false,
        val flattened: State<Boolean> = mutableStateOf(false),
        val grip: Rect? = null,
        val collapsed: State<Boolean> = mutableStateOf(false),
        val hidden: State<Boolean> = mutableStateOf(false),
        val content: @Composable (showGrip: Boolean) -> Unit,
    ) {
        /** Where it is, or is on its way to. */
        val at: Rect get() = grip?.takeIf { collapsed.value } ?: flat?.takeIf { flattened.value } ?: rect
    }

    /** Where the dash's menus go: along [side], growing out of [navbar] where there is one. */
    class Dock(val side: Side, val tint: Tint, val navbar: Panel? = null)

    /** In px: [insets] keep clear of [panels], if any. */
    class Bars(
        val displayId: Int,
        val insets: Rect,
        val panels: List<Panel>,
        val dock: Dock,
        /** Home's place on the display, which the rects are relative to. */
        val view: Rect,
        /** The status bar's thickness, the one bar that stays over the dash. */
        val dashTop: Int = 0,
    )

    var current by shared { mutableStateOf<Bars?>(null) }

    /** [icons]' key for the dash's button. */
    const val DASH = ":dash"

    /** The navbar's: the taskbar's by [DashApp.entry] and [DASH], as last laid out, placed as [Bars]' rects are. */
    val icons = HashMap<String, Bounds>()

    /** Those of [icons] the navbar leaves out, as they fly to the dash or back. */
    var away by shared { mutableStateOf(emptySet<String>()) }
}
