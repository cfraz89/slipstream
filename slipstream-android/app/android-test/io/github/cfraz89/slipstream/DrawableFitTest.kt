package io.github.cfraz89.slipstream

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrawableFitTest {
    @Test
    fun anAppIconsInsetsScaleWithIt() {
        val mark = GradientDrawable().apply {
            setColor(Color.WHITE)
            setSize(80, 80)
        }
        // More than all of a small icon.
        val inset = LayerDrawable(arrayOf(mark)).apply { setLayerInset(0, 120, 120, 120, 120) }
        val icon = AdaptiveIconDrawable(ColorDrawable(Color.BLUE), inset)
        val small = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888)
        icon.fill(Canvas(small), Rect(10, 10, 50, 50))
        assertEquals("the mark", Color.WHITE, small.getPixel(30, 30))
        assertEquals("round it", Color.BLUE, small.getPixel(30, 13))
        assertEquals("outside", Color.TRANSPARENT, small.getPixel(5, 5))
    }
}
