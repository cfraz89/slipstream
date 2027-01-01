package io.github.cfraz89.slipstream

import android.content.Context
import io.github.cfraz89.slipstream.aa.AndroidAuto
import io.github.cfraz89.slipstream.ui.R

enum class HomeMode { OFF, LOADING, PAUSED, WAITING, CONNECTING, FAILED }

enum class HomeAction(val label: String, val icon: Int?) {
    USE_SLIPSTREAM("Use Slipstream", R.drawable.ic_sl_play),
    RETRY("Retry", null),
}

/** A device listed on home; [enabled] is its Autoconnect. */
data class HomeDevice(val address: String, val title: String, val icon: DeviceIcon, val enabled: Boolean)

/** Under home's headline. */
sealed interface Hint {
    data class Text(val text: String) : Hint

    /** The devices Slipstream knows, at least one. */
    data class Known(val devices: List<HomeDevice>, val disconnected: String? = null) : Hint {
        /** On one line. */
        val summary get() = disconnected?.let { "Disconnected from $it" } ?: devices.joinToString { it.title }
    }
}

/** The phone remote's home outside a session; the service notification mirrors it. [action] is what it offers. */
data class HomeState(val mode: HomeMode, val headline: String, val hint: Hint?, val action: HomeAction? = null) {
    constructor(mode: HomeMode, headline: String, hint: String, action: HomeAction? = null) : this(mode, headline, Hint.Text(hint), action)
}

enum class NoticeAction { DISCONNECT, USE_SLIPSTREAM, RETRY, STOP }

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

/** The service notification's content. */
data class Notice(
    val title: CharSequence, val hint: Hint?, val actions: List<NoticeAction>,
    val screen: RideScreen? = null,
) {
    val liveUpdate get() = screen != null
    val iconPackage get() = (screen as? RideScreen.App)?.packageName

    constructor(title: CharSequence, text: String, actions: List<NoticeAction>) : this(title, Hint.Text(text), actions)

    companion object {
        fun of(
            video: Session.VideoState?, app: CharSequence, status: Status,
            screen: RideScreen = RideScreen.Starting, label: (String) -> String = { it }, home: () -> HomeState,
        ): Notice {
            if (video == Session.VideoState.STREAMING) {
                val text = when (screen) {
                    RideScreen.Starting -> "Starting display"
                    RideScreen.Dashboard -> "In dashboard"
                    is RideScreen.App -> "In ${label(screen.packageName)}"
                }
                return Notice(app, Hint.Text(text), listOf(NoticeAction.DISCONNECT), screen)
            }
            if (video != null) return Notice(app, status.text, listOf(NoticeAction.DISCONNECT))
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
data class DeviceNotice(val tag: String, val title: String, val text: String, val address: String) {
    companion object {
        fun of(address: String, title: String): DeviceNotice {
            val tag = address.uppercase()
            return DeviceNotice(tag, "$title nearby", "Tap to connect", tag)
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
        devices: List<HomeDevice>,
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
        else -> HomeState(HomeMode.WAITING, status, known(devices, disconnected))
    }

    private fun failure(error: Throwable) = when (error) {
        is UserError -> HomeState(HomeMode.FAILED, error.title, error.reason, HomeAction.RETRY)
        else -> HomeState(HomeMode.FAILED, "Slipstream failed", error.message?.let(Hint::Text), HomeAction.RETRY)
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

    private fun known(devices: List<HomeDevice>, disconnected: String?) =
        if (devices.isEmpty()) Hint.Text("No known devices") else Hint.Known(devices, disconnected)

    /** Those with Autoconnect first. */
    fun devices(context: Context): List<HomeDevice> =
        Devices.all(context).map { HomeDevice(it.address, it.title, it.shownIcon, it.enabled) }.sortedByDescending { it.enabled }
}
