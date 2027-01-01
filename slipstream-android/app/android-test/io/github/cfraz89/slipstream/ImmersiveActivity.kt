package io.github.cfraz89.slipstream

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.Window
import android.view.WindowInsets

const val INSETS_TAG = "SlipstreamTestInsets"
const val KEEP_BARS = "keep_bars"

/**
 * Hides the system bars, unless [KEEP_BARS] is set, and logs the insets it gets for them. Runs
 * without the app's classes, Kotlin's library among them.
 */
open class ImmersiveActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.setDecorFitsSystemWindows(false)
        setContentView(Insets(this))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!intent.getBooleanExtra(KEEP_BARS, false)) window.insetsController?.hide(WindowInsets.Type.systemBars())
    }

    private class Insets(context: Context?) : View(context) {
        override fun onApplyWindowInsets(insets: WindowInsets?): WindowInsets? {
            val bars = insets?.getInsets(WindowInsets.Type.systemBars())
            if (bars != null) Log.i(INSETS_TAG, "" + bars.left + "," + bars.top + "," + bars.right + "," + bars.bottom)
            return insets
        }
    }
}

/** An [ImmersiveActivity] that's still there once another app has covered it. */
class StayingActivity : ImmersiveActivity()

/** The app's power saving screen, when started as Android does. */
class MinModeActivity : ImmersiveActivity()
