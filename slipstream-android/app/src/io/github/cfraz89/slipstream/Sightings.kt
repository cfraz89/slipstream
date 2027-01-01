package io.github.cfraz89.slipstream

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * When a scan last found each paired device, by upper-case address in elapsed time. A device missing
 * here may still be nearby, as not all answer scans.
 */
object Sightings {
    /** Several scans' worth, as one can miss a device. */
    const val FRESH_MS = 60_000L

    var all by shared { mutableStateOf(emptyMap<String, Long>()) }
        private set

    @Synchronized
    fun saw(address: String, now: Long) {
        all = fresh(all, now) + (address.uppercase() to now)
    }

    @Synchronized
    fun forget(address: String) {
        all = all - address.uppercase()
    }

    @Synchronized
    fun expire(now: Long) {
        all = fresh(all, now)
    }

    fun fresh(all: Map<String, Long>, now: Long) = all.filterValues { now - it < FRESH_MS }

    /** How long until the next goes stale. */
    fun staleIn(all: Map<String, Long>, now: Long): Long? = all.values.minOrNull()?.let { maxOf(0, it + FRESH_MS - now) }
}
