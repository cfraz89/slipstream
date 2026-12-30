package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a device's sound plays, and what picking an output keeps. */
class DeviceSoundTest {
    private val unknown = KnownDevice("00:11:22:33:44:55", "Dash")
    private val silent = unknown.copy(takesSound = false)

    @Test
    fun thePickCountsUnlessTheDeviceTakesNoSound() {
        for (device in listOf(unknown, unknown.copy(takesSound = true))) {
            assertEquals(SoundOutput.DEVICE, device.soundOutput)
            assertEquals(SoundOutput.PHONE, device.picking(SoundOutput.PHONE).soundOutput)
            assertEquals(SoundOutput.entries, device.soundOutputs)
        }
        assertEquals(SoundOutput.PHONE, silent.soundOutput)
        assertEquals(listOf(SoundOutput.PHONE), silent.soundOutputs)
    }

    @Test
    fun pickingThePhoneAgainKeepsTheDeviceForWhenItTakesSound() {
        val picked = silent.picking(SoundOutput.PHONE)
        assertEquals(SoundOutput.DEVICE, picked.sound)
        assertEquals(SoundOutput.DEVICE, picked.copy(takesSound = true).soundOutput)
    }
}
