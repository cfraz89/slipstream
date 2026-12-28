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

    /** Unlisted, and may be pairing for CarPlay. */
    NEW,

    /** Without CarPlay, as an intercom or a device with only Android Auto. */
    OTHER,
    ;

    companion object {
        /** [enabled] is null for an unlisted device. */
        fun of(enabled: Boolean?, services: Collection<UUID>) = when {
            enabled == true -> ENABLED
            enabled == false -> DISABLED
            services.isEmpty() || Bluetooth.IAP_ACCESSORY in services -> NEW
            else -> OTHER
        }
    }
}

data class InRange(val address: String, val standing: Standing, val takes: TakesAndroidAuto) {
    val leavable get() = when (standing) {
        Standing.DISABLED -> takes != TakesAndroidAuto.NO
        Standing.OTHER -> takes == TakesAndroidAuto.YES
        Standing.ENABLED, Standing.NEW -> false
    }
}

/** Whether Slipstream or Android Auto gets the next device. */
sealed interface Turn {
    data object Slipstream : Turn

    /** Left to it for the device at [address]; not [linked] once it's held or on WiFi. */
    data class AndroidAuto(
        val address: String,
        val takes: TakesAndroidAuto,
        val linked: Boolean,
        val projecting: Boolean,
    ) : Turn

    /** Slipstream withdraws only for a device sure to take Android Auto. */
    val paused get() = (this as? AndroidAuto)?.takeIf { it.takes == TakesAndroidAuto.YES }

    companion object {
        /** [held] unlinked lately; [busy] with a session or a device just found. */
        fun of(linked: List<InRange>, held: InRange?, busy: Boolean, projecting: Boolean): Turn {
            if (busy || linked.any { it.standing == Standing.ENABLED || it.standing == Standing.NEW }) return Slipstream
            val left = (linked + listOfNotNull(held)).filter { it.leavable }.minByOrNull { it.takes } ?: return Slipstream
            return AndroidAuto(left.address, left.takes, linked.any { it.address == left.address }, projecting)
        }

        /** Before anything links, as Android Auto dials a device at once. */
        fun blocks(turn: Turn, enabled: List<TakesAndroidAuto>) =
            turn == Slipstream && enabled.any { it != TakesAndroidAuto.NO }
    }
}
