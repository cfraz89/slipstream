package io.github.cfraz89.slipstream

import android.bluetooth.BluetoothClass.Device
import org.junit.Assert.assertEquals
import org.junit.Test

class ServiceProbeTest {
    @Test
    fun carsAreAskedNowNamedOrNot() {
        for (car in listOf(Device.AUDIO_VIDEO_HANDSFREE, Device.AUDIO_VIDEO_CAR_AUDIO)) {
            assertEquals(ServiceProbe.NOW, ServiceProbe.of(car, named = true))
            assertEquals(ServiceProbe.NOW, ServiceProbe.of(car, named = false))
        }
    }

    /** Some CarPlay devices call themselves headphones. */
    @Test
    fun otherAudioDevicesGoFirst() {
        assertEquals(ServiceProbe.FIRST, ServiceProbe.of(Device.AUDIO_VIDEO_HEADPHONES, named = false))
    }

    @Test
    fun unclassifiedDevicesNeedAName() {
        for (unclassified in listOf(Device.Major.UNCATEGORIZED, Device.Major.MISC, null)) {
            assertEquals(ServiceProbe.LAST, ServiceProbe.of(unclassified, named = true))
            assertEquals(ServiceProbe.NEVER, ServiceProbe.of(unclassified, named = false))
        }
    }

    @Test
    fun phonesComputersAndToysAreNeverAsked() {
        for (other in listOf(Device.PHONE_SMART, Device.COMPUTER_LAPTOP, Device.TOY_ROBOT, Device.WEARABLE_WRIST_WATCH)) {
            assertEquals(ServiceProbe.NEVER, ServiceProbe.of(other, named = true))
        }
    }
}
