package io.github.cfraz89.slipstream

/**
 * How a bar sits over what's under it. [flat]: square, along the whole edge, over an app. [collapsed]:
 * down to its grip. [hidden]: under the overlay.
 */
data class NavbarLook(val flat: Boolean, val collapsed: Boolean, val hidden: Boolean) {
    companion object {
        /**
         * [covered]: an app is over home. [grips]: the bar may collapse. [overlay]: it's open, over
         * the navbar and under the status bar. A hidden bar keeps its look, to fade as it was.
         */
        fun of(kind: Navbar.Kind, covered: Boolean, immersive: Boolean, grips: Boolean, revealed: Boolean, overlay: Boolean): NavbarLook {
            val hidden = overlay && kind == Navbar.Kind.NAVBAR
            val flat = covered && (hidden || !overlay)
            return NavbarLook(flat, collapsed = grips && flat && immersive && !revealed, hidden)
        }
    }
}
