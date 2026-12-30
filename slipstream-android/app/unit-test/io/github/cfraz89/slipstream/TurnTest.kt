package io.github.cfraz89.slipstream

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnTest {
    private val handsFree = UUID.fromString("0000111e-0000-1000-8000-00805f9b34fb")

    private fun device(name: String, use: DeviceUse?, vararg services: UUID, takes: Boolean? = null) =
        InRange(name, Standing.of(use, services.toList()), TakesAndroidAuto.of(takes, services.toList()))

    private val enabled = device("enabled", DeviceUse.ENABLED, Bluetooth.IAP_ACCESSORY, Bluetooth.ANDROID_AUTO)
    private val disabled = device("disabled", DeviceUse.DISABLED, Bluetooth.IAP_ACCESSORY, Bluetooth.ANDROID_AUTO)
    private val silent = device("silent", DeviceUse.DISABLED)
    private val androidAutoOnly = device("aa", null, handsFree, Bluetooth.ANDROID_AUTO)
    private val intercom = device("intercom", null, handsFree)

    private fun turn(vararg linked: InRange, held: InRange? = null, busy: Boolean = false, projecting: Boolean = false) =
        Turn.of(linked.toList(), held, busy, projecting)

    private fun left(device: InRange, linked: Boolean = true, projecting: Boolean = false) =
        Turn.AndroidAuto(device.address, linked, projecting)

    @Test
    fun oneConnectedByHandIsSlipstreamsWithoutAutoconnect() {
        val services = listOf(Bluetooth.IAP_ACCESSORY, Bluetooth.ANDROID_AUTO)
        for (use in listOf(DeviceUse.DISABLED, DeviceUse.UNSET)) {
            val once = InRange("once", Standing.of(use, services, once = true), TakesAndroidAuto.YES)
            assertEquals(Turn.Slipstream, turn(once))
        }
    }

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
        assertEquals(left(disabled), turn(disabled))
        assertEquals(left(disabled, projecting = true), turn(disabled, projecting = true))
    }

    /** Blocked, it could never be seen to take Android Auto. */
    @Test
    fun soIsOneNotKnownToTakeIt() {
        assertEquals(left(silent), turn(silent))
        assertEquals(left(disabled), turn(silent, disabled))
    }

    /** CarPlay stays up for it while it's offered. */
    @Test
    fun anUnsetDeviceIsLeftOnlyIfKnownToTakeIt() {
        assertEquals(Turn.Slipstream, turn(device("new", DeviceUse.UNSET)))
        assertEquals(Turn.Slipstream, turn(device("new", DeviceUse.UNSET, Bluetooth.IAP_ACCESSORY)))
        val takes = device("new", DeviceUse.UNSET, takes = true)
        assertEquals(left(takes), turn(takes))
    }

    @Test
    fun anyDeviceLeftToItPauses() {
        assertNull(Turn.Slipstream.paused)
        assertEquals(left(silent), turn(silent).paused)
        assertEquals(left(disabled), turn(disabled).paused)
    }

    @Test
    fun aDisabledDeviceWithoutAndroidAutoIsnt() {
        assertEquals(Turn.Slipstream, turn(device("dash", DeviceUse.DISABLED, Bluetooth.IAP_ACCESSORY)))
        assertEquals(Turn.Slipstream, turn(device("dash", DeviceUse.DISABLED, takes = false)))
    }

    @Test
    fun aDeviceWithOnlyAndroidAutoIsLeftToIt() = assertEquals(left(androidAutoOnly), turn(androidAutoOnly))

    @Test
    fun anIntercomChangesNothing() {
        assertEquals(Turn.Slipstream, turn(intercom))
        assertEquals(left(disabled), turn(intercom, disabled))
    }

    @Test
    fun anEnabledDeviceWins() {
        assertEquals(Turn.Slipstream, turn(enabled, disabled))
        assertEquals(Turn.Slipstream, turn(enabled, held = disabled))
    }

    @Test
    fun soDoesOneThatMayBePairing() {
        assertEquals(Turn.Slipstream, turn(device("new", null), disabled))
        assertEquals(Turn.Slipstream, turn(device("new", null, Bluetooth.IAP_ACCESSORY, Bluetooth.ANDROID_AUTO), disabled))
    }

    @Test
    fun nothingIsHandedOverMidSession() = assertEquals(Turn.Slipstream, turn(disabled, busy = true))

    /** Projecting, it's on WiFi with no link. */
    @Test
    fun aHeldDeviceStaysLeft() =
        assertEquals(left(disabled, linked = false, projecting = true), turn(held = disabled, projecting = true))

    @Test
    fun aHeldDeviceEnabledSinceDoesnt() = assertEquals(Turn.Slipstream, turn(held = enabled))

    @Test
    fun blocksOnlyForAnEnabledDeviceThatMayTakeAndroidAuto() {
        assertFalse(Turn.blocks(Turn.Slipstream, emptyList()))
        assertFalse(Turn.blocks(Turn.Slipstream, listOf(TakesAndroidAuto.NO)))
        assertTrue(Turn.blocks(Turn.Slipstream, listOf(TakesAndroidAuto.NO, TakesAndroidAuto.YES)))
        assertTrue(Turn.blocks(Turn.Slipstream, listOf(TakesAndroidAuto.UNKNOWN)))
        assertFalse(Turn.blocks(left(disabled), listOf(TakesAndroidAuto.YES)))
    }
}
