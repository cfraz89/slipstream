package io.github.cfraz89.slipstream

import androidx.annotation.StringRes

/** What tapping a device on home does. */
enum class DeviceAction(@StringRes val label: Int) {
    CONNECT(R.string.connect),
    RECONNECT(R.string.reconnect),
    PAIR(R.string.pair),
}

/** A device on home, which is a button while it [State.Offers] something. */
data class DeviceRow(
    val address: String,
    val title: String,
    val icon: DeviceIcon,
    val kind: Kind,
    /** False doesn't mean it's away; see [Sightings]. */
    val detected: Boolean,
    val state: State,
) {
    sealed interface Kind {
        data class Known(val autoconnect: Boolean) : Kind

        /** Nothing to edit or remove yet. */
        data object New : Kind
    }

    sealed interface State {
        data class Offers(val action: DeviceAction, val note: Wording? = null) : State
        data object Removing : State
    }

    companion object {
        /** The known [devices] in their order, so none moves under a finger, then those only found [nearby]. */
        fun of(
            devices: List<HomeDevice>,
            nearby: List<NearbyDevice>,
            detected: Set<String>,
            removing: String? = null,
        ): List<DeviceRow> {
            fun state(address: String, nearby: NearbyDevice.State?) =
                if (address.equals(removing, ignoreCase = true)) State.Removing else offer(nearby)
            val known = devices.map { device ->
                val found = nearby.firstOrNull { it.address.equals(device.address, ignoreCase = true) }?.state
                DeviceRow(
                    device.address, device.title, device.icon, Kind.Known(device.enabled),
                    detected.any { it.equals(device.address, ignoreCase = true) },
                    state(device.address, found),
                )
            }
            val found = nearby.filter { new -> devices.none { it.address.equals(new.address, ignoreCase = true) } }.map {
                DeviceRow(
                    it.address, it.name, DeviceIcon.guess(it.name), Kind.New,
                    detected = true,
                    state(it.address, it.state),
                )
            }
            return known + found
        }

        private fun offer(nearby: NearbyDevice.State?) = when (nearby) {
            NearbyDevice.State.UNPAIRED -> State.Offers(DeviceAction.PAIR, wording(R.string.tap_to_pair))
            NearbyDevice.State.DISCONNECTED -> State.Offers(DeviceAction.RECONNECT, wording(R.string.disconnected))
            else -> State.Offers(DeviceAction.CONNECT)
        }
    }
}
