package io.github.cfraz89.slipstream

import android.graphics.Rect
import android.view.WindowInsets

/** The system bars that full-screen apps see where ours are. */
object AppInsets {
    /** Frames by WindowInsets.Type, leaving [apps] of [display]. */
    fun frames(display: Rect, apps: Rect): Map<Int, Rect> = buildMap {
        if (apps.top > display.top) put(WindowInsets.Type.statusBars(), Rect(display).apply { bottom = apps.top })
        val side = when {
            apps.bottom < display.bottom -> Rect(display).apply { top = apps.bottom }
            apps.left > display.left -> Rect(display).apply { right = apps.left }
            apps.right < display.right -> Rect(display).apply { left = apps.right }
            else -> null
        }
        if (side != null) put(WindowInsets.Type.navigationBars(), side)
    }
}
