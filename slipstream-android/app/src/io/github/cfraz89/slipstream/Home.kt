package io.github.cfraz89.slipstream

import android.content.Context
import androidx.annotation.StringRes
import io.github.cfraz89.slipstream.aa.AndroidAuto

/** [FAILED] is one attempt; [DOWN] lasts until it's fixed. */
enum class HomeMode { OFF, LOADING, PAUSED, WAITING, CONNECTING, FAILED, DOWN }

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

sealed interface NoticeAction {
    data object Disconnect : NoticeAction
    data object UseSlipstream : NoticeAction
    data object Retry : NoticeAction
    data object Stop : NoticeAction
    data class Connect(val device: HomeDevice) : NoticeAction
}

sealed interface RideScreen {
    data object Starting : RideScreen
    data object Dashboard : RideScreen
    data class App(val packageName: String) : RideScreen

    companion object {
        fun of(seen: Seen?, dashOpen: Boolean, androidAuto: Boolean): RideScreen = when {
            androidAuto -> App(AndroidAuto.PACKAGE)
            seen == null -> Starting
            dashOpen || !seen.covered -> Dashboard
            else -> seen.front?.let(::App) ?: Starting
        }
    }
}

/** The service notification's content. [streamingTo] has a Live Update, with its icon. */
data class Notice(
    val title: Wording, val hint: Hint?, val actions: List<NoticeAction>,
    val streamingTo: DeviceIcon? = null,
) {
    val liveUpdate get() = streamingTo != null

    constructor(title: Wording, text: Wording, actions: List<NoticeAction>) : this(title, Hint.Text(text), actions)

    companion object {
        fun of(
            video: Session.VideoState?, app: Wording, status: Status, device: HomeDevice? = null,
            screen: RideScreen = RideScreen.Starting, label: (String) -> String = { it }, home: () -> HomeState,
        ): Notice {
            if (video == Session.VideoState.STREAMING && device != null) {
                val text = when (screen) {
                    RideScreen.Starting -> wording(R.string.ride_starting)
                    RideScreen.Dashboard -> wording(R.string.ride_dashboard)
                    is RideScreen.App -> Wording.Plain(label(screen.packageName))
                }
                return Notice(Wording.Plain(device.title), Hint.Text(text), listOf(NoticeAction.Disconnect), device.icon)
            }
            if (video != null) return Notice(app, status.text, listOf(NoticeAction.Disconnect))
            val state = home()
            if (state.mode == HomeMode.LOADING) {
                val text = if (status.text == SlipstreamService.WAITING) SlipstreamService.STARTING else status.text
                return Notice(app, text, listOf(NoticeAction.Stop))
            }
            val offered = when (state.action) {
                HomeAction.USE_SLIPSTREAM -> listOf(NoticeAction.UseSlipstream)
                HomeAction.RETRY -> listOf(NoticeAction.Retry)
                null -> (state.hint as? Hint.Known)?.devices.orEmpty().map(NoticeAction::Connect)
            }
            return Notice(state.headline, state.hint, (offered + NoticeAction.Stop).take(MAX_ACTIONS))
        }

        /** Android shows no more. */
        private const val MAX_ACTIONS = 3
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
        fault: Fault?,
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
        fault == Fault.ONE_OFF -> HomeState(HomeMode.FAILED, status, null, HomeAction.RETRY)
        fault == Fault.LASTING -> HomeState(HomeMode.DOWN, status, null, HomeAction.RETRY)
        status != SlipstreamService.WAITING && status != wording(R.string.status_ended) ->
            HomeState(HomeMode.CONNECTING, status, null)
        pairing != null -> HomeState(HomeMode.CONNECTING, wording(R.string.pairing_with, pairing), null)
        !setup.getOrNull().isNullOrEmpty() ->
            HomeState(HomeMode.WAITING, wording(R.string.setup_needed), Wording.Joined(setup.getOrNull().orEmpty(), "\n"))
        listening is Loadable.Loading -> HomeState(HomeMode.LOADING, SlipstreamService.STARTING, null)
        else -> HomeState(HomeMode.WAITING, status, known(devices, disconnected))
    }

    private fun failure(error: Throwable) = when (error) {
        is UserError -> HomeState(HomeMode.DOWN, error.title, error.reason, HomeAction.RETRY)
        else -> HomeState(HomeMode.DOWN, wording(R.string.slipstream_failed), error.reason()?.let(Hint::Text), HomeAction.RETRY)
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
        Devices.all(context).map(::listed).sortedByDescending { it.enabled }

    /** By [name] if it isn't listed. */
    fun device(context: Context, address: String, name: String): HomeDevice =
        listed(Devices.all(context).firstOrNull { it.address.equals(address, ignoreCase = true) } ?: KnownDevice(address, name))

    private fun listed(device: KnownDevice) = HomeDevice(device.address, device.title, device.shownIcon, device.enabled)
}
