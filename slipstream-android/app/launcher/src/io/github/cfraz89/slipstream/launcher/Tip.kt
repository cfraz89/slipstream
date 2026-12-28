package io.github.cfraz89.slipstream.launcher

/** What the hints along the overlay can't say, up until the rider does it. */
enum class Tip {
    /** The overlay opens over an app. */
    REOPEN,
    /** For a device with only a touchscreen. */
    TOUCH,
}

/** For a device's buttons, null with none. */
val OverlayPad?.tip: Tip? get() = when {
    this == null -> Tip.TOUCH
    current.opener != null -> Tip.REOPEN
    else -> null
}
