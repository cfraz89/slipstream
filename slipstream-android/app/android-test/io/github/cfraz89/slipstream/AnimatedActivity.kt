package io.github.cfraz89.slipstream

import android.app.Activity
import android.os.Bundle
import android.widget.ProgressBar

/** Spins without pause. Runs without the app's classes, Kotlin's library among them. */
class AnimatedActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(ProgressBar(this))
    }
}
