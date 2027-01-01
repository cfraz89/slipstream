package io.github.cfraz89.slipstream

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.withSave

/** Fills [at] of [canvas]. */
fun Drawable.fill(canvas: Canvas, at: Rect) {
    val before = copyBounds()
    canvas.withSave {
        if (this@fill is AdaptiveIconDrawable) {
            // At its full size, scaled: its layers can have insets for its density, which bounds don't scale.
            setBounds(0, 0, intrinsicWidth, intrinsicHeight)
            translate(at.left.toFloat(), at.top.toFloat())
            scale(at.width().toFloat() / intrinsicWidth, at.height().toFloat() / intrinsicHeight)
            clipPath(iconMask)
            background?.draw(this)
            foreground?.draw(this)
        } else {
            bounds = at
            draw(this)
        }
    }
    bounds = before
}
