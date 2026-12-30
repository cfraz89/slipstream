package io.github.cfraz89.slipstream

/** What tapping a device on home does. */
enum class DeviceAction(val label: String) {
    CONNECT("Connect now"),
    RETRY("Try again"),
    RECONNECT("Reconnect"),
    ENABLE("Enable"),
    PAIR("Pair"),
}

enum class DeviceSection(val title: String) {
    AUTO("Auto-connect"),
    DISABLED("Disabled"),
    NEARBY("Nearby"),
}

/** A device on home, which is a button while it [State.Offers] something. */
data class DeviceRow(val address: String, val title: String, val icon: DeviceIcon, val section: DeviceSection, val state: State) {
    sealed interface State {
        data class Offers(val action: DeviceAction, val note: String? = null) : State
        data object Connecting : State

        /** While another connects. */
        data object Waiting : State
    }

    /** Whether home is connecting, and to which device where that's known. */
    data class Connecting(val address: String?)

    data class Failure(val address: String, val message: String)

    companion object {
        /** The known [devices] in their order, then those only found [nearby]. */
        fun of(devices: List<HomeDevice>, nearby: List<NearbyDevice>, connecting: Connecting?, failure: Failure?): List<DeviceRow> {
            fun state(address: String, offer: () -> State.Offers) = when {
                connecting == null -> offer()
                address.equals(connecting.address, ignoreCase = true) -> State.Connecting
                else -> State.Waiting
            }
            val known = devices.map { device ->
                val found = nearby.firstOrNull { it.address.equals(device.address, ignoreCase = true) }?.state
                val failed = failure?.takeIf { it.address.equals(device.address, ignoreCase = true) }
                DeviceRow(
                    device.address, device.title, device.icon,
                    if (device.enabled) DeviceSection.AUTO else DeviceSection.DISABLED,
                    state(device.address) { offer(device.enabled, found, failed) },
                )
            }
            val found = nearby.filter { new -> devices.none { it.address.equals(new.address, ignoreCase = true) } }.map {
                DeviceRow(
                    it.address, it.name, DeviceIcon.guess(it.name), DeviceSection.NEARBY,
                    state(it.address) { offer(enabled = false, it.state, failed = null) },
                )
            }
            return known + found
        }

        private fun offer(enabled: Boolean, nearby: NearbyDevice.State?, failed: Failure?) = when {
            nearby == NearbyDevice.State.UNPAIRED -> State.Offers(DeviceAction.PAIR)
            !enabled -> State.Offers(DeviceAction.ENABLE, "Nearby".takeIf { nearby == NearbyDevice.State.DISABLED })
            nearby == NearbyDevice.State.DISCONNECTED -> State.Offers(DeviceAction.RECONNECT, "Disconnected")
            failed != null -> State.Offers(DeviceAction.RETRY, failed.message)
            else -> State.Offers(DeviceAction.CONNECT)
        }
    }
}
