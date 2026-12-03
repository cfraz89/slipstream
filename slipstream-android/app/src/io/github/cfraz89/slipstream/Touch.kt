package io.github.cfraz89.slipstream

/** Panel pixels. */
fun interface Touch {
    fun touch(action: Int, pointer: Int, panelX: Float, panelY: Float)

    companion object {
        const val DOWN = 0
        const val UP = 1
        const val MOVE = 2
    }
}
