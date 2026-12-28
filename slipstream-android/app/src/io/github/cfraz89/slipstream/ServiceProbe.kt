package io.github.cfraz89.slipstream

import android.bluetooth.BluetoothClass

/** When to ask an unpaired device a scan found for its services, which pages it. */
enum class ServiceProbe {
    /** Ahead of the rest of the scan. */
    NOW,
    FIRST,
    LAST,
    NEVER;

    companion object {
        private const val MAJOR_MASK = 0x1f00
        private val CAR = setOf(
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
        )

        fun isCar(deviceClass: Int?) = deviceClass in CAR

        /**
         * Few besides CarPlay devices answer, and turning Bluetooth off while one is paged can crash the
         * Pixel 10's Bluetooth a minute later. Nameless unclassified ones are mostly phones' BLE addresses.
         */
        fun of(deviceClass: Int?, named: Boolean): ServiceProbe = when {
            isCar(deviceClass) -> NOW
            deviceClass == null -> if (named) LAST else NEVER
            else -> when (deviceClass and MAJOR_MASK) {
                BluetoothClass.Device.Major.AUDIO_VIDEO -> FIRST
                BluetoothClass.Device.Major.UNCATEGORIZED, BluetoothClass.Device.Major.MISC ->
                    if (named) LAST else NEVER
                else -> NEVER
            }
        }
    }
}
