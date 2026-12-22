package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.NearbyUnit.State.DISABLED
import io.github.cfraz89.slipstream.NearbyUnit.State.PAIRING
import io.github.cfraz89.slipstream.NearbyUnit.State.UNPAIRED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NearbyUnitsTest {
    private val car = NearbyUnit("00:11:22:33:44:55", "Car", DISABLED)
    private val bike = NearbyUnit("AA:BB:CC:DD:EE:FF", "Bike", UNPAIRED)
    private val van = NearbyUnit("12:34:56:78:9A:BC", "Van", UNPAIRED)

    @Test
    fun everyDisabledAndUnpairedUnitIsOffered() {
        assertEquals(listOf(car, bike, van), NearbyUnits.offered(listOf(car, bike, van), waiting = true))
    }

    @Test
    fun nothingIsOfferedUnlessWaiting() {
        assertEquals(emptyList<NearbyUnit>(), NearbyUnits.offered(listOf(car, bike), waiting = false))
    }

    @Test
    fun aPairingUnitShowsInTheHeadlineNotTheCard() {
        val pairing = bike.copy(state = PAIRING)
        val units = listOf(car, pairing, van)
        assertEquals(listOf(car, van), NearbyUnits.offered(units, waiting = true))
        assertEquals(pairing, NearbyUnits.pairing(units))
        assertNull(NearbyUnits.pairing(listOf(car, van)))
    }

    @Test
    fun putAppendsInArrivalOrder() {
        assertEquals(listOf(car, bike, van), NearbyUnits.put(NearbyUnits.put(listOf(car), bike), van))
    }

    @Test
    fun putReplacesTheSameAddressInPlace() {
        val pairing = NearbyUnit(bike.address.lowercase(), "Bike", PAIRING)
        assertEquals(listOf(car, pairing, van), NearbyUnits.put(listOf(car, bike, van), pairing))
    }

    @Test
    fun removeDropsAnAddressWhateverItsCase() {
        assertEquals(listOf(car, van), NearbyUnits.remove(listOf(car, bike, van), bike.address.lowercase()))
    }

    @Test
    fun removeWithAStateOnlyWhileInIt() {
        val units = listOf(car, bike)
        assertEquals(units, NearbyUnits.remove(units, bike.address, PAIRING))
        assertEquals(listOf(car), NearbyUnits.remove(units, bike.address, UNPAIRED))
    }

    @Test
    fun aDisabledUnitStaysWhateverItsBond() {
        for (bonded in listOf(false, true)) {
            for (bonding in listOf(false, true)) {
                assertEquals(listOf(car), NearbyUnits.settle(listOf(car), { bonded }, { bonding }))
            }
        }
    }

    @Test
    fun anUnpairedUnitLeavesOnceBondingOrBonded() {
        assertEquals(listOf(bike), NearbyUnits.settle(listOf(bike), { false }, { false }))
        assertEquals(emptyList<NearbyUnit>(), NearbyUnits.settle(listOf(bike), { false }, { true }))
        assertEquals(emptyList<NearbyUnit>(), NearbyUnits.settle(listOf(bike), { true }, { false }))
    }

    @Test
    fun pairingEndsWhenBondingDoes() {
        val pairing = bike.copy(state = PAIRING)
        assertEquals(listOf(pairing), NearbyUnits.settle(listOf(pairing), { false }, { true }))
        assertEquals(emptyList<NearbyUnit>(), NearbyUnits.settle(listOf(pairing), { true }, { false }))
        assertEquals(emptyList<NearbyUnit>(), NearbyUnits.settle(listOf(pairing), { false }, { false }))
    }

    @Test
    fun settleJudgesEachUnitByItsOwnAddress() {
        val pairing = van.copy(state = PAIRING)
        val bonding = setOf(pairing.address)
        val settled = NearbyUnits.settle(listOf(car, bike, pairing), { false }, { it in bonding })
        assertEquals(listOf(car, bike, pairing), settled)
    }
}
