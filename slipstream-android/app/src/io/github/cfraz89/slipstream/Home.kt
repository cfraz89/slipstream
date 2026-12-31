package io.github.cfraz89.slipstream

import android.content.Context
import io.github.cfraz89.slipstream.ui.R

enum class HomeMode { OFF, LOADING, PAUSED, WAITING, CONNECTING, FAILED }

enum class HomeAction(val label: String, val icon: Int?) {
    USE_SLIPSTREAM("Use Slipstream", R.drawable.ic_sl_play),
    RETRY("Retry", null),
}

/** The phone remote's home outside a session; the service notification mirrors it. [action] is what it offers. */
data class HomeState(val mode: HomeMode, val headline: String, val hint: String?, val action: HomeAction? = null)

enum class NoticeAction { DISCONNECT, USE_SLIPSTREAM, RETRY, STOP }

/** The service notification's content. */
data class Notice(val title: CharSequence, val text: String?, val actions: List<NoticeAction>, val liveUpdate: Boolean = false) {
    companion object {
        /** In a session, [app]'s name over the [status]; otherwise [home]'s headline and hint, or the status while it loads. */
        fun of(video: Session.VideoState?, app: CharSequence, status: Status, home: () -> HomeState): Notice {
            if (video != null) {
                return Notice(app, status.text, listOf(NoticeAction.DISCONNECT), liveUpdate = video == Session.VideoState.STREAMING)
            }
            val state = home()
            if (state.mode == HomeMode.LOADING) {
                val text = if (status.text == SlipstreamService.WAITING) SlipstreamService.STARTING else status.text
                return Notice(app, text, listOf(NoticeAction.STOP))
            }
            val actions = when (state.action) {
                HomeAction.USE_SLIPSTREAM -> listOf(NoticeAction.USE_SLIPSTREAM, NoticeAction.STOP)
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
        paused: Turn.AndroidAuto?,
        setup: Loadable<List<String>>,
        listening: Loadable<Unit>,
        devices: List<String>,
        enabled: Boolean = true,
        pairing: String? = null,
        disconnected: String? = null,
    ): HomeState = when {
        setup is Loadable.Loading -> HomeState(HomeMode.LOADING, "", null)
        !enabled -> HomeState(HomeMode.OFF, "Slipstream disabled", null)
        listening is Loadable.Failed -> failure(listening.error)
        paused != null -> left(context, paused)
        retryable -> HomeState(HomeMode.FAILED, status, null, HomeAction.RETRY)
        status != SlipstreamService.WAITING && !status.startsWith("Session ended") ->
            HomeState(HomeMode.CONNECTING, status, null)
        pairing != null -> HomeState(HomeMode.CONNECTING, "Pairing with $pairing", null)
        !setup.getOrNull().isNullOrEmpty() -> HomeState(HomeMode.WAITING, "Setup needed", setup.getOrNull().orEmpty().joinToString("\n"))
        listening is Loadable.Loading -> HomeState(HomeMode.LOADING, SlipstreamService.STARTING, null)
        else -> HomeState(HomeMode.WAITING, status, disconnected?.let { "Disconnected from $it" } ?: waiting(devices))
    }

    private fun failure(error: Throwable) = when (error) {
        is UserError -> HomeState(HomeMode.FAILED, error.title, error.reason, HomeAction.RETRY)
        else -> HomeState(HomeMode.FAILED, "Slipstream failed", error.message, HomeAction.RETRY)
    }

    private fun left(context: Context, turn: Turn.AndroidAuto): HomeState {
        val title = Devices.title(context, turn.address, Bluetooth.name(context, turn.address))
        return HomeState(
            HomeMode.PAUSED,
            if (turn.projecting) "$title using Android Auto" else "Leaving $title to Android Auto",
            null,
            // Unlisted, it has no CarPlay.
            HomeAction.USE_SLIPSTREAM.takeIf { Devices.known(context, turn.address) },
        )
    }

    private fun waiting(devices: List<String>): String = when (devices.size) {
        0 -> "No devices enabled"
        1 -> "Waiting for ${devices[0]}"
        else -> "Waiting for one of:\n" + devices.joinToString("\n")
    }

    fun enabledDevices(context: Context): List<String> = Devices.all(context).filter { it.enabled }.map { it.title }
}
