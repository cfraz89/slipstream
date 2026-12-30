package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.DeviceRow.Kind
import io.github.cfraz89.slipstream.DeviceRow.State.Connecting
import io.github.cfraz89.slipstream.DeviceRow.State.Offers
import io.github.cfraz89.slipstream.DeviceRow.State.Removing
import io.github.cfraz89.slipstream.DeviceRow.State.Waiting
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceRowTest {
    private val bike = HomeDevice("AA:BB:CC:DD:EE:01", "Bike", DeviceIcon.BIKE, enabled = true)
    private val bench = HomeDevice("AA:BB:CC:DD:EE:02", "Bench", DeviceIcon.SCREEN, enabled = true)
    private val car = HomeDevice("AA:BB:CC:DD:EE:03", "Car", DeviceIcon.CAR, enabled = false)

    private fun nearby(address: String, state: NearbyDevice.State) = NearbyDevice(address.lowercase(), "Found", state)

    private fun rows(
        vararg nearby: NearbyDevice,
        detected: Set<String> = emptySet(),
        connecting: DeviceRow.Connecting? = null,
        failure: DeviceRow.Failure? = null,
    ) = DeviceRow.of(listOf(bike, bench, car), nearby.toList(), detected, connecting, failure)

    private fun states(rows: List<DeviceRow>) = rows.map { it.state }

    @Test
    fun anyKnownDeviceConnectsWithOrWithoutAutoconnect() {
        val rows = rows()
        assertEquals(listOf(Kind.Known(true), Kind.Known(true), Kind.Known(false)), rows.map { it.kind })
        assertEquals(List(3) { Offers(DeviceAction.CONNECT) }, states(rows))
    }

    @Test
    fun aKnownDeviceNearbyIsListedOnce() {
        val rows = rows(nearby(car.address, NearbyDevice.State.DISABLED), nearby(bike.address, NearbyDevice.State.DISCONNECTED))
        assertEquals(listOf("Bike", "Bench", "Car"), rows.map { it.title })
        assertEquals(Offers(DeviceAction.RECONNECT, "Disconnected"), rows[0].state)
        assertEquals(Offers(DeviceAction.CONNECT), rows[2].state)
    }

    @Test
    fun aDetectedDeviceSaysSoWhereItIs() {
        val rows = rows(detected = setOf(bench.address.lowercase(), car.address))
        assertEquals(listOf("Bike", "Bench", "Car"), rows.map { it.title })
        assertEquals(listOf(false, true, true), rows.map { it.detected })
        assertEquals(
            listOf(Offers(DeviceAction.CONNECT), Offers(DeviceAction.CONNECT, "Nearby"), Offers(DeviceAction.CONNECT, "Nearby")),
            states(rows),
        )
    }

    @Test
    fun aDisconnectedDeviceStillThereSaysNearby() {
        val rows = rows(nearby(bike.address, NearbyDevice.State.DISCONNECTED), detected = setOf(bike.address))
        assertEquals(Offers(DeviceAction.RECONNECT, "Nearby"), rows[0].state)
    }

    @Test
    fun aNewDeviceNearbyOffersPairing() {
        val new = rows(nearby("AA:BB:CC:DD:EE:04", NearbyDevice.State.UNPAIRED)).last()
        assertEquals("Found", new.title)
        assertEquals(Kind.New, new.kind)
        assertEquals(Offers(DeviceAction.PAIR, "Tap to pair"), new.state)
    }

    @Test
    fun aKnownDeviceThatLostItsPairingOffersIt() {
        assertEquals(
            Offers(DeviceAction.PAIR, "Tap to pair"),
            rows(nearby(bike.address, NearbyDevice.State.UNPAIRED)).first().state,
        )
    }

    @Test
    fun aDeviceBeingRemovedOffersNothing() {
        val rows = DeviceRow.of(listOf(bike, car), emptyList(), emptySet(), removing = car.address)
        assertEquals(listOf(Offers(DeviceAction.CONNECT), Removing), states(rows))
    }

    @Test
    fun onlyTheConnectingDeviceShowsIt() {
        assertEquals(listOf(Waiting, Connecting, Waiting), states(rows(connecting = DeviceRow.Connecting(bench.address.lowercase()))))
        assertEquals(listOf(Waiting, Waiting, Waiting), states(rows(connecting = DeviceRow.Connecting(null))))
    }

    @Test
    fun aFailureIsOnItsDeviceUntilItConnectsAgain() {
        val failure = DeviceRow.Failure(bench.address, "No answer")
        assertEquals(
            listOf(Offers(DeviceAction.CONNECT), Offers(DeviceAction.RETRY, "No answer"), Offers(DeviceAction.CONNECT)),
            states(rows(failure = failure)),
        )
        assertEquals(Connecting, rows(connecting = DeviceRow.Connecting(bench.address), failure = failure)[1].state)
    }
}
