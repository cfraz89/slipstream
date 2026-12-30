package io.github.cfraz89.slipstream

/** What holds for the device at [address] until it's been unlinked for a while; [unlinkedAt] is null while it has a link. */
data class UntilGone(val address: String, val unlinkedAt: Long? = null) {
    /** Some devices relink moments after a session, so a brief gap doesn't end it. */
    fun next(now: Long, linked: Boolean, goneMs: Long): UntilGone? = when {
        linked -> copy(unlinkedAt = null)
        unlinkedAt == null -> copy(unlinkedAt = now)
        now - unlinkedAt >= goneMs -> null
        else -> this
    }

    fun endsIn(now: Long, goneMs: Long): Long? = unlinkedAt?.let { it + goneMs - now }

    fun isFor(address: String) = this.address.equals(address, ignoreCase = true)
}
