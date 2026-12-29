package io.github.cfraz89.slipstream

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import io.github.cfraz89.slipstream.launcher.R

/** The navbar's and status bar's. [pill] is behind the taskbar's apps, and [accent] outlines the one on top. */
enum class BarColors(val background: Color, val foreground: Color, val pill: Color, private val accentId: Int) {
    DARK(Color(0xff121418), Color(0xffe2e2e9), Color(0xff262a31), R.color.accent),
    LIGHT(Color(0xfff3f3fa), Color(0xff1a1c20), Color(0xffdfe1e9), R.color.accent_light);

    val accent @Composable get() = colorResource(accentId)

    companion object {
        val themed @Composable get() = if (isSystemInDarkTheme()) DARK else LIGHT
    }
}
