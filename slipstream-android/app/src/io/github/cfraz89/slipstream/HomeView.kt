package io.github.cfraz89.slipstream

/** What home shows under its logo: [top], then [body]. */
data class HomeView(val top: Top, val body: Body) {
    sealed interface Top {
        data class Headline(val text: Wording, val hint: Wording?) : Top

        data class Failed(val title: Wording, val reason: Wording?, val retry: Retry, val fault: Fault) : Top
    }

    sealed interface Retry {
        data object Service : Retry
        data class Device(val row: DeviceRow, val action: DeviceAction) : Retry
    }

    sealed interface Body {
        data object Empty : Body

        /** [address] is the device whose attempt can be cancelled; null while pairing, which Android's dialog cancels. */
        data class Connecting(val address: String?) : Body

        data class Devices(val rows: List<DeviceRow>) : Body
    }

    data class ConnectionFailure(val address: String, val reason: Wording?)

    companion object {
        /** [connecting] is the address being connected to. Setup issues, where [setUp] is false, have the devices' place. */
        fun of(
            home: HomeState, setUp: Boolean, connecting: String?, failure: ConnectionFailure?, devices: () -> List<DeviceRow>,
        ): HomeView {
            if (home.mode == HomeMode.CONNECTING) return HomeView(Top.Headline(home.headline, null), Body.Connecting(connecting))
            val rows = if (home.mode in LISTED && setUp) devices() else emptyList()
            val reason = (home.hint as? Hint.Text)?.text
            val top = when (home.mode) {
                HomeMode.FAILED -> Top.Failed(home.headline, reason, Retry.Service, Fault.ONE_OFF)
                HomeMode.DOWN -> Top.Failed(home.headline, reason, Retry.Service, Fault.LASTING)
                else -> failure?.let { failed(it, rows) } ?: Top.Headline(home.headline, reason?.takeIf { setUp && rows.isEmpty() })
            }
            return HomeView(top, if (rows.isEmpty()) Body.Empty else Body.Devices(rows))
        }

        /** Of the device being connected to or paired with; null for the app's logo. */
        fun deviceIcon(mode: HomeMode, connecting: String?, devices: () -> List<DeviceRow>): DeviceIcon? =
            if (mode != HomeMode.CONNECTING || connecting == null) null
            else devices().firstOrNull { it.address.equals(connecting, ignoreCase = true) }?.icon

        private val LISTED =setOf(HomeMode.WAITING, HomeMode.FAILED)

        private fun failed(failure: ConnectionFailure, rows: List<DeviceRow>): Top.Failed? {
            val row = rows.firstOrNull { it.address.equals(failure.address, ignoreCase = true) } ?: return null
            val offer = row.state as? DeviceRow.State.Offers ?: return null
            return Top.Failed(wording(R.string.couldnt_connect, row.title), failure.reason, Retry.Device(row, offer.action), Fault.ONE_OFF)
        }
    }
}
