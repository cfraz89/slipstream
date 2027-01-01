package io.github.cfraz89.slipstream

import java.util.UUID

/** Whether a device takes wireless Android Auto. */
enum class TakesAndroidAuto {
    YES,
    NO,
    UNKNOWN,
    ;

    companion object {
        /** [KnownDevice.androidAuto] as [known], else by the [services] it lists, which can be none. */
        fun of(known: Boolean?, services: Collection<UUID>) = when {
            known != null -> if (known) YES else NO
            Bluetooth.ANDROID_AUTO in services -> YES
            Bluetooth.IAP_ACCESSORY in services -> NO
            else -> UNKNOWN
        }
    }
}

/** What a linked device is to Slipstream. */
enum class Standing {
    ENABLED,
    DISABLED,

    /** Listed, with an offer to connect it. */
    UNSET,

    /** Unlisted, and may be pairing for CarPlay. */
    NEW,

    /** Without CarPlay, as an intercom or a device with only Android Auto. */
    OTHER,
    ;

    companion object {
        /** [use] is null for an unlisted device; [once] is [Devices.once]. */
        fun of(use: DeviceUse?, services: Collection<UUID>, once: Boolean = false) = when {
            once || use == DeviceUse.ENABLED -> ENABLED
            use == DeviceUse.DISABLED -> DISABLED
            use == DeviceUse.UNSET -> UNSET
            services.isEmpty() || Bluetooth.IAP_ACCESSORY in services -> NEW
            else -> OTHER
        }
    }
}

data class InRange(val address: String, val standing: Standing, val takes: TakesAndroidAuto) {
    /** One that can't be told to take Android Auto is left to it only by the user's choice. */
    val leavable get() = when (standing) {
        Standing.DISABLED -> takes != TakesAndroidAuto.NO
        Standing.UNSET, Standing.OTHER -> takes == TakesAndroidAuto.YES
        Standing.ENABLED, Standing.NEW -> false
    }
}

/** Whether Slipstream or Android Auto gets the next device. */
sealed interface Turn {
    data object Slipstream : Turn

    /** Left to it for the device at [address]; not [linked] once it's held or on WiFi. */
    data class AndroidAuto(val address: String, val linked: Boolean, val projecting: Boolean) : Turn

    /** Slipstream withdraws meanwhile, as a device refused CarPlay may not try Android Auto. */
    val paused get() = this as? AndroidAuto

    companion object {
        /** [held] unlinked lately; [busy] with a session or a device just found. */
        fun of(linked: List<InRange>, held: InRange?, busy: Boolean, projecting: Boolean): Turn {
            if (busy || linked.any { it.standing == Standing.ENABLED || it.standing == Standing.NEW }) return Slipstream
            val left = (linked + listOfNotNull(held)).filter { it.leavable }.minByOrNull { it.takes } ?: return Slipstream
            return AndroidAuto(left.address, linked.any { it.address == left.address }, projecting)
        }

        /** Before anything links, as Android Auto dials a device at once. */
        fun blocks(turn: Turn, enabled: List<TakesAndroidAuto>) =
            turn == Slipstream && enabled.any { it != TakesAndroidAuto.NO }
    }
}
