package io.github.cfraz89.slipstream

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The phone remote's home outside a session, which the notification mirrors. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class HomeStateTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val left = Turn.AndroidAuto("00:11:22:33:44:55", linked = true, projecting = false)

    private fun state(
        status: String = SlipstreamService.WAITING,
        retryable: Boolean = false,
        paused: Boolean = false,
        projecting: Boolean = false,
        setup: Loadable<List<String>> = Loadable.Loaded(emptyList()),
        enabled: Boolean = true,
        pairing: String? = null,
        listening: Loadable<Unit> = Loadable.Loaded(Unit),
        disconnected: String? = null,
        devices: List<HomeDevice> = listOf(dash),
    ) = Home.state(
        context, status, retryable, left.copy(projecting = projecting).takeIf { paused }, setup, listening, devices,
        enabled, pairing, disconnected,
    )

    private val dash = HomeDevice("00:11:22:33:44:00", "Dash", DeviceIcon.BIKE, enabled = true)

    private val stopped = Loadable.Failed(UserError("Slipstream stopped", "Android stopped it"))

    private fun issues(vararg texts: String) = Loadable.Loaded(texts.toList())

    @Test
    fun waitingWithNothingWrong() {
        val home = state()
        assertEquals(HomeMode.WAITING, home.mode)
        assertEquals(SlipstreamService.WAITING, home.headline)
        assertNull(home.action)
    }

    @Test
    fun theKnownDevicesAreListedWithTheEnabledFirst() {
        Devices.setEnabled(context, "00:11:22:33:44:01", "Car", false)
        Devices.setEnabled(context, "00:11:22:33:44:02", "CFMOTO", true)
        val devices = Home.devices(context)
        assertEquals(
            listOf(
                HomeDevice("00:11:22:33:44:02", "CFMOTO", DeviceIcon.BIKE, true),
                HomeDevice("00:11:22:33:44:01", "Car", DeviceIcon.CAR, false),
            ),
            devices,
        )
        val hint = state(devices = devices).hint as Hint.Known
        assertEquals(devices, hint.devices)
        assertEquals("CFMOTO", hint.summary)
        assertEquals("No devices enabled", Hint.Known(devices.drop(1)).summary)
        assertEquals(Hint.Text("No known devices"), state(devices = emptyList()).hint)
    }

    @Test
    fun aDeviceDisconnectedByHandIsSaidInstead() {
        assertEquals(Hint.Known(listOf(dash)), state().hint)
        assertEquals(
            HomeState(HomeMode.WAITING, SlipstreamService.WAITING, "Disconnected from Dash"),
            state(disconnected = "Dash"),
        )
    }

    @Test
    fun setupStillBeingCheckedIsLoading() {
        assertEquals(HomeState(HomeMode.LOADING, "", null), state(setup = Loadable.Loading))
    }

    @Test
    fun aFailedSetupCheckShowsNoIssues() {
        assertEquals(state(), state(setup = Loadable.Failed(IllegalStateException())))
    }

    @Test
    fun aRetryableStatusFailsWithRetry() {
        assertEquals(
            HomeState(HomeMode.FAILED, "Couldn't connect", null, HomeAction.RETRY),
            state("Couldn't connect", retryable = true),
        )
    }

    @Test
    fun anyOtherStatusIsConnecting() {
        assertEquals(HomeState(HomeMode.CONNECTING, "Connecting to Dash", null), state("Connecting to Dash"))
    }

    @Test
    fun anEndedSessionIsWaitingAgain() {
        assertEquals(HomeMode.WAITING, state("Session ended: unplugged").mode)
    }

    @Test
    fun pairingShowsAsConnecting() {
        assertEquals(HomeState(HomeMode.CONNECTING, "Pairing with Dash", null), state(pairing = "Dash"))
    }

    @Test
    fun setupIssuesWhileWaiting() {
        assertEquals(HomeState(HomeMode.WAITING, "Setup needed", "A\nB"), state(setup = issues("A", "B")))
    }

    @Test
    fun blockedInputOnlyWarns() {
        assertEquals(state(), state(setup = Loadable.Loaded(SetupIssue.blocking(listOf(SetupIssue.INPUT_BLOCKED)))))
        assertEquals(
            state(setup = issues(SetupIssue.VPN.text)),
            state(setup = Loadable.Loaded(SetupIssue.blocking(listOf(SetupIssue.INPUT_BLOCKED, SetupIssue.VPN)))),
        )
    }

    @Test
    fun refusedSettingsOnlyWarn() {
        assertEquals(state(), state(setup = Loadable.Loaded(SetupIssue.blocking(listOf(SetupIssue.SETTINGS_REFUSED)))))
    }

    @Test
    fun anUnblockedAndroidAutoOnlyWarns() {
        val issues = listOf(SetupIssue.BLOCK_REFUSED, SetupIssue.BLOCK_DISABLES)
        assertEquals(state(), state(setup = Loadable.Loaded(SetupIssue.blocking(issues))))
    }

    @Test
    fun aDeviceLeftToAndroidAutoOffersSlipstream() {
        Devices.setEnabled(context, left.address, "Dash", false)
        assertEquals(
            HomeState(HomeMode.PAUSED, "Leaving ${left.address} to Android Auto", null, HomeAction.USE_SLIPSTREAM),
            state(paused = true),
        )
        assertEquals("${left.address} using Android Auto", state(paused = true, projecting = true).headline)
    }

    @Test
    fun aDeviceWithoutCarPlayDoesnt() = assertNull(state(paused = true).action)

    @Test
    fun notListeningYetIsStarting() {
        assertEquals(HomeState(HomeMode.LOADING, "Starting", null), state(listening = Loadable.Loading))
    }

    @Test
    fun failingToListenIsAnErrorWithRetry() {
        assertEquals(
            HomeState(HomeMode.FAILED, "Slipstream stopped", "Android stopped it", HomeAction.RETRY),
            state(listening = stopped),
        )
    }

    /** Bluetooth off or missing permissions, say. */
    @Test
    fun aSetupIssueExplainsNotListening() {
        assertEquals("Setup needed", state(setup = issues("A"), listening = Loadable.Loading).headline)
    }

    /** Loading, then disabled, then not listening, then paused, then failed, then connecting, then pairing, then issues. */
    @Test
    fun precedence() {
        assertEquals(HomeMode.OFF, state(enabled = false, listening = stopped).mode)
        assertEquals("Slipstream stopped", state("x", true, true, setup = issues("A"), pairing = "p", listening = stopped).headline)
        assertEquals(HomeMode.LOADING, state("x", true, true, setup = Loadable.Loading, enabled = false, pairing = "p").mode)
        assertEquals(HomeMode.OFF, state("x", true, true, setup = issues("A"), enabled = false, pairing = "p").mode)
        assertEquals(HomeMode.PAUSED, state("x", true, true, setup = issues("A"), pairing = "p").mode)
        assertEquals(HomeMode.FAILED, state("x", true, false, setup = issues("A"), pairing = "p").mode)
        assertEquals(HomeState(HomeMode.CONNECTING, "x", null), state("x", false, false, setup = issues("A"), pairing = "p"))
        assertEquals(HomeState(HomeMode.CONNECTING, "Pairing with p", null), state(setup = issues("A"), pairing = "p"))
    }
}
