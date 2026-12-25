package io.github.cfraz89.slipstream.launcher

import android.graphics.Rect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.shared

/** Supplied by the app: bars home floats over its edges on one display; main thread. */
object HomeBars {
    /**
     * A bar in a window of its own over home and its apps, blurring what's under it; [rect] and
     * [corner] in px. While [flattened], it fills [flat] instead, square and opaque. While
     * [collapsed], it shrinks to [grip], opaque.
     */
    class Panel(
        val rect: Rect,
        val corner: Float,
        val tint: Int,
        val flat: Rect? = null,
        val flattened: State<Boolean> = mutableStateOf(false),
        val grip: Rect? = null,
        val collapsed: State<Boolean> = mutableStateOf(false),
        val content: @Composable (showGrip: Boolean) -> Unit,
    )

    /** In px: [insets] keep the overlay clear of [panels], if any. */
    class Bars(
        val displayId: Int,
        val insets: Rect,
        val panels: List<Panel>,
        /** Home's place on the display, which the rects are relative to. */
        val view: Rect = Rect(),
    )

    var current by shared { mutableStateOf<Bars?>(null) }
}
