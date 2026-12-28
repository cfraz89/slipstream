package io.github.cfraz89.slipstream

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnTest {
    private val handsFree = UUID.fromString("0000111e-0000-1000-8000-00805f9b34fb")

    private fun device(name: String, enabled: Boolean?, vararg services: UUID, takes: Boolean? = null) =
        InRange(name, Standing.of(enabled, services.toList()), TakesAndroidAuto.of(takes, services.toList()))

    private val bike = device("bike", true, Bluetooth.IAP_ACCESSORY, Bluetooth.ANDROID_AUTO)
    private val car = device("car", false, Bluetooth.IAP_ACCESSORY, Bluetooth.ANDROID_AUTO)
    private val silentCar = device("silent", false)
    private val androidAutoOnly = device("aa", null, handsFree, Bluetooth.ANDROID_AUTO)
    private val intercom = device("intercom", null, handsFree)

    private fun turn(vararg linked: InRange, held: InRange? = null, busy: Boolean = false, projecting: Boolean = false) =
        Turn.of(linked.toList(), held, busy, projecting)

    private fun left(device: InRange, linked: Boolean = true, projecting: Boolean = false) =
        Turn.AndroidAuto(device.address, device.takes, linked, projecting)

    @Test
    fun aDeviceTakesAndroidAutoIfKnownToOrListed() {
        assertEquals(TakesAndroidAuto.YES, TakesAndroidAuto.of(true, emptyList()))
        assertEquals(TakesAndroidAuto.YES, TakesAndroidAuto.of(null, listOf(Bluetooth.ANDROID_AUTO)))
        assertEquals(TakesAndroidAuto.YES, TakesAndroidAuto.of(true, listOf(Bluetooth.IAP_ACCESSORY)))
        assertEquals(TakesAndroidAuto.NO, TakesAndroidAuto.of(null, listOf(Bluetooth.IAP_ACCESSORY)))
    }

    @Test
    fun theUsersNoOutranksWhatItLists() {
        assertEquals(TakesAndroidAuto.NO, TakesAndroidAuto.of(false, listOf(Bluetooth.ANDROID_AUTO)))
        assertEquals(TakesAndroidAuto.NO, TakesAndroidAuto.of(false, emptyList()))
    }

    /** Some answer SDP with nothing, or leave CarPlay out. */
    @Test
    fun unlistedServicesLeaveItUnknown() {
        assertEquals(TakesAndroidAuto.UNKNOWN, TakesAndroidAuto.of(null, emptyList()))
        assertEquals(TakesAndroidAuto.UNKNOWN, TakesAndroidAuto.of(null, listOf(handsFree)))
    }

    @Test
    fun nothingLinkedIsSlipstreams() = assertEquals(Turn.Slipstream, turn())

    @Test
    fun aDisabledDeviceIsLeftToAndroidAuto() {
        assertEquals(left(car), turn(car))
        assertEquals(left(car, projecting = true), turn(car, projecting = true))
    }

    /** Blocked, it could never be seen to take Android Auto. */
    @Test
    fun soIsOneNotKnownToTakeItButUnsurely() {
        assertEquals(left(silentCar), turn(silentCar))
        assertEquals(left(car), turn(silentCar, car))
    }

    @Test
    fun onlyASureOnePauses() {
        assertNull(Turn.Slipstream.paused)
        assertNull(turn(silentCar).paused)
        assertEquals(left(car), turn(car).paused)
    }

    @Test
    fun aDisabledDeviceWithoutAndroidAutoIsnt() =
        assertEquals(Turn.Slipstream, turn(device("dash", false, Bluetooth.IAP_ACCESSORY)))

    @Test
    fun aCarWithOnlyAndroidAutoIsLeftToIt() = assertEquals(left(androidAutoOnly), turn(androidAutoOnly))

    @Test
    fun anIntercomChangesNothing() {
        assertEquals(Turn.Slipstream, turn(intercom))
        assertEquals(left(car), turn(intercom, car))
    }

    @Test
    fun anEnabledDeviceWins() {
        assertEquals(Turn.Slipstream, turn(bike, car))
        assertEquals(Turn.Slipstream, turn(bike, held = car))
    }

    @Test
    fun soDoesOneThatMayBePairing() {
        assertEquals(Turn.Slipstream, turn(device("new", null), car))
        assertEquals(Turn.Slipstream, turn(device("new", null, Bluetooth.IAP_ACCESSORY, Bluetooth.ANDROID_AUTO), car))
    }

    @Test
    fun nothingIsHandedOverMidSession() = assertEquals(Turn.Slipstream, turn(car, busy = true))

    /** Projecting, it's on WiFi with no link. */
    @Test
    fun aHeldDeviceStaysLeft() = assertEquals(left(car, linked = false, projecting = true), turn(held = car, projecting = true))

    @Test
    fun aHeldDeviceEnabledSinceDoesnt() = assertEquals(Turn.Slipstream, turn(held = bike))

    @Test
    fun blocksOnlyForAnEnabledDeviceThatMayTakeAndroidAuto() {
        assertFalse(Turn.blocks(Turn.Slipstream, emptyList()))
        assertFalse(Turn.blocks(Turn.Slipstream, listOf(TakesAndroidAuto.NO)))
        assertTrue(Turn.blocks(Turn.Slipstream, listOf(TakesAndroidAuto.NO, TakesAndroidAuto.YES)))
        assertTrue(Turn.blocks(Turn.Slipstream, listOf(TakesAndroidAuto.UNKNOWN)))
        assertFalse(Turn.blocks(left(car), listOf(TakesAndroidAuto.YES)))
    }
}
