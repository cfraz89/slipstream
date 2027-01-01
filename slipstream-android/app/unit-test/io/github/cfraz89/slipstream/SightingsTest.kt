package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SightingsTest {
    private val seen = mapOf("AA" to 1_000L, "BB" to 31_000L)

    @Test
    fun aSightingLastsAMinute() {
        assertEquals(setOf("AA", "BB"), Sightings.fresh(seen, 60_999).keys)
        assertEquals(setOf("BB"), Sightings.fresh(seen, 61_000).keys)
    }

    @Test
    fun theOldestGoesStaleFirst() {
        assertEquals(20_000L, Sightings.staleIn(seen, 41_000))
        assertEquals(0L, Sightings.staleIn(seen, 90_000))
        assertNull(Sightings.staleIn(emptyMap(), 0))
    }
}
