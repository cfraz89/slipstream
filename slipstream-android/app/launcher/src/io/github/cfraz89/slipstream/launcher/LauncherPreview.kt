package io.github.cfraz89.slipstream.launcher

object LauncherPreview {
    /** Set by the preview, so back closes it at once. */
    @Volatile var onExit: (() -> Unit)? = null

    /** Null outside a preview. */
    @Volatile var profile: String? = null
}
