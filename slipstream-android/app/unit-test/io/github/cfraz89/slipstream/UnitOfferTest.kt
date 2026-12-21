package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Test

class UnitOfferTest {
    private val asking = "00:11:22:33:44:55" to "Head Unit"
    private val found = "unpaired unit"

    @Test
    fun nothingUnlessWaiting() {
        assertEquals(UnitOffer.None, UnitOffer.of(false, asking, found))
        assertEquals(UnitOffer.None, UnitOffer.of(false, null, found))
    }

    @Test
    fun nothingWithNothingFound() {
        assertEquals(UnitOffer.None, UnitOffer.of<String>(true, null, null))
    }

    @Test
    fun aDisabledUnitAskingIsOfferedEnabling() {
        assertEquals(UnitOffer.Enable("00:11:22:33:44:55", "Head Unit"), UnitOffer.of<String>(true, asking, null))
    }

    @Test
    fun anUnpairedUnitIsOfferedPairing() {
        assertEquals(UnitOffer.Pair(found), UnitOffer.of(true, null, found))
    }

    @Test
    fun oneAtATimeTheAskingUnitFirst() {
        assertEquals(UnitOffer.Enable("00:11:22:33:44:55", "Head Unit"), UnitOffer.of(true, asking, found))
    }
}
