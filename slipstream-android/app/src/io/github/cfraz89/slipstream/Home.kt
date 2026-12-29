package io.github.cfraz89.slipstream

import android.bluetooth.BluetoothDevice
import android.content.Context
import io.github.cfraz89.slipstream.ui.R

enum class HomeMode { OFF, LOADING, PAUSED, WAITING, CONNECTING, FAILED }

enum class HomeAction(val label: String, val icon: Int?) {
    RESUME("Resume", R.drawable.ic_sl_play),
    RETRY("Retry", null),
}

/** A device listed on home, disabled unless [enabled]. */
data class HomeDevice(val title: String, val icon: DeviceIcon, val enabled: Boolean)

/** Under home's headline. */
sealed interface Hint {
    data class Text(val text: String) : Hint

    /** The devices Slipstream knows, at least one. */
    data class Known(val devices: List<HomeDevice>) : Hint {
        /** On one line. */
        val summary get() = devices.filter { it.enabled }.joinToString { it.title }.ifEmpty { "No devices enabled" }
    }
}

/** The phone remote's home outside a session; the service notification mirrors it. */
data class HomeState(val mode: HomeMode, val headline: String, val hint: Hint?) {
    constructor(mode: HomeMode, headline: String, hint: String) : this(mode, headline, Hint.Text(hint))

    val action: HomeAction?
        get() = when (mode) {
            HomeMode.PAUSED -> HomeAction.RESUME
            HomeMode.FAILED -> HomeAction.RETRY
            else -> null
        }
}

enum class NoticeAction { DISCONNECT, RESUME, RETRY, STOP }

/** The service notification's content. */
data class Notice(val title: CharSequence, val hint: Hint?, val actions: List<NoticeAction>) {
    constructor(title: CharSequence, text: String, actions: List<NoticeAction>) : this(title, Hint.Text(text), actions)

    companion object {
        /** In a session, [app]'s name over the [status]; otherwise [home]'s headline and hint, or the status while it loads. */
        fun of(session: Boolean, app: CharSequence, status: Status, home: () -> HomeState): Notice {
            if (session) return Notice(app, status.text, listOf(NoticeAction.DISCONNECT))
            val state = home()
            if (state.mode == HomeMode.LOADING) {
                val text = if (status.text == SlipstreamService.WAITING) SlipstreamService.STARTING else status.text
                return Notice(app, text, listOf(NoticeAction.STOP))
            }
            val actions = when (state.action) {
                HomeAction.RESUME -> listOf(NoticeAction.RESUME)
                HomeAction.RETRY -> listOf(NoticeAction.RETRY, NoticeAction.STOP)
                null -> listOf(NoticeAction.STOP)
            }
            return Notice(state.headline, state.hint, actions)
        }
    }
}

/** A disabled device's offer to connect, one per device, tagged by its [address]. */
data class DeviceNotice(val tag: String, val title: String, val text: String, val address: String) {
    companion object {
        fun of(address: String, title: String): DeviceNotice {
            val tag = address.uppercase()
            return DeviceNotice(tag, "$title (Disabled)", "Tap to connect", tag)
        }
    }
}

object Home {
    fun state(
        context: Context,
        status: String,
        retryable: Boolean,
        pausedFor: BluetoothDevice?,
        setup: Loadable<List<String>>,
        listening: Loadable<Unit>,
        devices: List<HomeDevice>,
        enabled: Boolean = true,
        pairing: String? = null,
        disconnected: String? = null,
    ): HomeState = when {
        setup is Loadable.Loading -> HomeState(HomeMode.LOADING, "", null)
        !enabled -> HomeState(HomeMode.OFF, "Slipstream disabled", null)
        listening is Loadable.Failed -> failure(listening.error)
        pausedFor != null -> HomeState(HomeMode.PAUSED, "Paused",paused(context, pausedFor))
        retryable -> HomeState(HomeMode.FAILED, status, null)
        status != SlipstreamService.WAITING && !status.startsWith("Session ended") ->
            HomeState(HomeMode.CONNECTING, status, null)
        pairing != null -> HomeState(HomeMode.CONNECTING, "Pairing with $pairing", null)
        !setup.getOrNull().isNullOrEmpty() -> HomeState(HomeMode.WAITING, "Setup needed", setup.getOrNull().orEmpty().joinToString("\n"))
        listening is Loadable.Loading -> HomeState(HomeMode.LOADING, SlipstreamService.STARTING, null)
        else -> HomeState(HomeMode.WAITING, status, disconnected?.let { Hint.Text("Disconnected from $it") } ?: known(devices))
    }

    private fun failure(error: Throwable) = when (error) {
        is UserError -> HomeState(HomeMode.FAILED, error.title, error.reason)
        else -> HomeState(HomeMode.FAILED, "Slipstream failed", error.message?.let(Hint::Text))
    }

    private fun name(device: BluetoothDevice): String = try {
        device.name ?: device.address
    } catch (e: SecurityException) {
        device.address
    }

    private fun paused(context: Context, device: BluetoothDevice): String {
        val title = Devices.title(context, device.address, name(device))
        return if (Bluetooth.pausedOnAndroidAuto) "$title using Android Auto" else "Allowing Android Auto on $title"
    }

    private fun known(devices: List<HomeDevice>) = if (devices.isEmpty()) Hint.Text("No known devices") else Hint.Known(devices)

    /** The enabled first. */
    fun devices(context: Context): List<HomeDevice> =
        Devices.all(context).map { HomeDevice(it.title, it.shownIcon, it.enabled) }.sortedByDescending { it.enabled }
}
