package io.github.cfraz89.slipstream

import android.content.Context
import androidx.annotation.StringRes

enum class HomeMode { OFF, LOADING, PAUSED, WAITING, CONNECTING, FAILED }

enum class HomeAction(@StringRes val label: Int, val icon: Int?) {
    USE_SLIPSTREAM(R.string.use_slipstream, R.drawable.ic_sl_play),
    RETRY(R.string.retry, null),
}

/** A device listed on home; [enabled] is its Autoconnect. */
data class HomeDevice(val address: String, val title: String, val icon: DeviceIcon, val enabled: Boolean)

/** Under home's headline. */
sealed interface Hint {
    data class Text(val text: Wording) : Hint

    /** The devices Slipstream knows, at least one. */
    data class Known(val devices: List<HomeDevice>, val disconnected: String? = null) : Hint {
        /** On one line. */
        val summary: Wording
            get() = disconnected?.let { wording(R.string.disconnected_from, it) } ?: Wording.Plain(devices.joinToString { it.title })
    }
}

/** The phone remote's home outside a session; the service notification mirrors it. [action] is what it offers. */
data class HomeState(val mode: HomeMode, val headline: Wording, val hint: Hint?, val action: HomeAction? = null) {
    constructor(mode: HomeMode, headline: Wording, hint: Wording, action: HomeAction? = null) : this(mode, headline, Hint.Text(hint), action)
}

enum class NoticeAction { DISCONNECT, USE_SLIPSTREAM, RETRY, STOP }

/** The service notification's content. */
data class Notice(val title: Wording, val hint: Hint?, val actions: List<NoticeAction>) {
    constructor(title: Wording, text: Wording, actions: List<NoticeAction>) : this(title, Hint.Text(text), actions)

    companion object {
        /** In a session, [app]'s name over the [status]; otherwise [home]'s headline and hint, or the status while it loads. */
        fun of(session: Boolean, app: Wording, status: Status, home: () -> HomeState): Notice {
            if (session) return Notice(app, status.text, listOf(NoticeAction.DISCONNECT))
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

/** An offer to connect a device without Autoconnect, one per device, tagged by its [address]. */
data class DeviceNotice(val tag: String, val title: Wording, val text: Wording, val address: String) {
    companion object {
        fun of(address: String, title: String): DeviceNotice {
            val tag = address.uppercase()
            return DeviceNotice(tag, wording(R.string.device_nearby, title), wording(R.string.tap_to_connect), tag)
        }
    }
}

object Home {
    fun state(
        context: Context,
        status: Wording,
        retryable: Boolean,
        paused: Turn.AndroidAuto?,
        setup: Loadable<List<Wording>>,
        listening: Loadable<Unit>,
        devices: List<HomeDevice>,
        enabled: Boolean = true,
        pairing: String? = null,
        disconnected: String? = null,
    ): HomeState = when {
        setup is Loadable.Loading -> HomeState(HomeMode.LOADING, Wording.Plain(""), null)
        !enabled -> HomeState(HomeMode.OFF, wording(R.string.slipstream_disabled), null)
        listening is Loadable.Failed -> failure(listening.error)
        paused != null -> left(context, paused)
        retryable -> HomeState(HomeMode.FAILED, status, null, HomeAction.RETRY)
        status != SlipstreamService.WAITING && status != wording(R.string.status_ended) ->
            HomeState(HomeMode.CONNECTING, status, null)
        pairing != null -> HomeState(HomeMode.CONNECTING, wording(R.string.pairing_with, pairing), null)
        !setup.getOrNull().isNullOrEmpty() ->
            HomeState(HomeMode.WAITING, wording(R.string.setup_needed), Wording.Joined(setup.getOrNull().orEmpty(), "\n"))
        listening is Loadable.Loading -> HomeState(HomeMode.LOADING, SlipstreamService.STARTING, null)
        else -> HomeState(HomeMode.WAITING, status, known(devices, disconnected))
    }

    private fun failure(error: Throwable) = when (error) {
        is UserError -> HomeState(HomeMode.FAILED, error.title, error.reason, HomeAction.RETRY)
        else -> HomeState(HomeMode.FAILED, wording(R.string.slipstream_failed), error.reason()?.let(Hint::Text), HomeAction.RETRY)
    }

    private fun left(context: Context, turn: Turn.AndroidAuto): HomeState {
        val title = Devices.title(context, turn.address, Bluetooth.name(context, turn.address))
        return HomeState(
            HomeMode.PAUSED,
            wording(if (turn.projecting) R.string.using_android_auto else R.string.leaving_to_android_auto, title),
            null,
            // Unlisted, it has no CarPlay.
            HomeAction.USE_SLIPSTREAM.takeIf { Devices.known(context, turn.address) },
        )
    }

    private fun known(devices: List<HomeDevice>, disconnected: String?) =
        if (devices.isEmpty()) Hint.Text(wording(R.string.no_known_devices)) else Hint.Known(devices, disconnected)

    /** Those with Autoconnect first. */
    fun devices(context: Context): List<HomeDevice> =
        Devices.all(context).map { HomeDevice(it.address, it.title, it.shownIcon, it.enabled) }.sortedByDescending { it.enabled }
}
