package io.github.cfraz89.slipstream

/** How the navbar sits against what's beside it. [flat]: square and opaque against an app. [collapsed]: down to its grip. */
data class NavbarLook(val flat: Boolean, val collapsed: Boolean) {
    companion object {
        /** [covered]: an app is over home. [grips]: the bar may collapse. [overlay]: it's open, with the bar over it. */
        fun of(covered: Boolean, immersive: Boolean, grips: Boolean, revealed: Boolean, overlay: Boolean): NavbarLook {
            val flat = covered && !overlay
            return NavbarLook(flat, collapsed = grips && flat && immersive && !revealed)
        }
    }
}
