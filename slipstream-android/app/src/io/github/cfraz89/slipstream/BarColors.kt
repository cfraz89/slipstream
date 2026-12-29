package io.github.cfraz89.slipstream

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** The navbar's and status bar's. [on] is behind a button whose panel is open, [pill] behind the taskbar's apps. */
enum class BarColors(val background: Color, val foreground: Color, val on: Color, val pill: Color) {
    DARK(Color(0xff121418), Color(0xffe2e2e9), Color(0xff3a3f4a), Color(0xff262a31)),
    LIGHT(Color(0xfff3f3fa), Color(0xff1a1c20), Color(0xffcdd3e0), Color(0xffdfe1e9));

    companion object {
        val themed @Composable get() = if (isSystemInDarkTheme()) DARK else LIGHT
    }
}
