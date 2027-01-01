package io.github.cfraz89.slipstream

import androidx.annotation.StringRes

/** What tapping a device on home does. */
enum class DeviceAction(@StringRes val label: Int) {
    CONNECT(R.string.connect),
    RETRY(R.string.try_again),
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
        data object Connecting : State
        data object Removing : State

        /** While another connects. */
        data object Waiting : State
    }

    /** Whether home is connecting, and to which device where that's known. */
    data class Connecting(val address: String?)

    data class Failure(val address: String, val message: Wording)

    companion object {
        /** The known [devices] in their order, so none moves under a finger, then those only found [nearby]. */
        fun of(
            devices: List<HomeDevice>,
            nearby: List<NearbyDevice>,
            detected: Set<String>,
            connecting: Connecting? = null,
            failure: Failure? = null,
            removing: String? = null,
        ): List<DeviceRow> {
            fun state(address: String, offer: () -> State.Offers) = when {
                address.equals(removing, ignoreCase = true) -> State.Removing
                connecting == null -> offer()
                address.equals(connecting.address, ignoreCase = true) -> State.Connecting
                else -> State.Waiting
            }
            val known = devices.map { device ->
                val found = nearby.firstOrNull { it.address.equals(device.address, ignoreCase = true) }?.state
                val failed = failure?.takeIf { it.address.equals(device.address, ignoreCase = true) }
                DeviceRow(
                    device.address, device.title, device.icon, Kind.Known(device.enabled),
                    detected.any { it.equals(device.address, ignoreCase = true) },
                    state(device.address) { offer(found, failed) },
                )
            }
            val found = nearby.filter { new -> devices.none { it.address.equals(new.address, ignoreCase = true) } }.map {
                DeviceRow(
                    it.address, it.name, DeviceIcon.guess(it.name), Kind.New,
                    detected = true,
                    state(it.address) { offer(it.state, failed = null) },
                )
            }
            return known + found
        }

        private fun offer(nearby: NearbyDevice.State?, failed: Failure?) = when {
            nearby == NearbyDevice.State.UNPAIRED -> State.Offers(DeviceAction.PAIR, wording(R.string.tap_to_pair))
            nearby == NearbyDevice.State.DISCONNECTED -> State.Offers(DeviceAction.RECONNECT, wording(R.string.disconnected))
            failed != null -> State.Offers(DeviceAction.RETRY, failed.message)
            else -> State.Offers(DeviceAction.CONNECT)
        }
    }
}
