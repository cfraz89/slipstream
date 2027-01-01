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

    private val x = Wording.Plain("x")

    private fun state(
        status: Wording = SlipstreamService.WAITING,
        fault: Fault? = null,
        paused: Boolean = false,
        projecting: Boolean = false,
        setup: Loadable<List<Wording>> =Loadable.Loaded(emptyList()),
        enabled: Boolean = true,
        pairing: String? = null,
        listening: Loadable<Unit> = Loadable.Loaded(Unit),
        disconnected: String? = null,
        devices: List<HomeDevice> = listOf(dash),
    ) = Home.state(
        context, status, fault, left.copy(projecting = projecting).takeIf { paused }, setup, listening, devices,
        enabled, pairing, disconnected,
    )

    private val dash = HomeDevice("00:11:22:33:44:00", "Dash", DeviceIcon.BIKE, enabled = true)

    private val stop = UserError(wording(R.string.slipstream_stopped), wording(R.string.android_stopped_it))
    private val stopped = Loadable.Failed(stop)

    private val a = Loadable.Loaded(listOf<Wording>(Wording.Plain("A")))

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
        assertEquals(Wording.Plain("CFMOTO, Car"), hint.summary)
        assertEquals(Hint.Text(wording(R.string.no_known_devices)),state(devices = emptyList()).hint)
    }

    @Test
    fun aDeviceDisconnectedByHandIsSaidOverTheList() {
        assertEquals(Hint.Known(listOf(dash)), state().hint)
        val hint = state(disconnected = "Dash").hint as Hint.Known
        assertEquals("Disconnected from Dash", hint.summary.text(context))
        assertEquals(listOf(dash), hint.devices)
    }

    @Test
    fun setupStillBeingCheckedIsLoading() {
        assertEquals(HomeState(HomeMode.LOADING, Wording.Plain(""), null), state(setup = Loadable.Loading))
    }

    @Test
    fun aFailedSetupCheckShowsNoIssues() {
        assertEquals(state(), state(setup = Loadable.Failed(IllegalStateException())))
    }

    @Test
    fun aFaultOffersRetry() {
        assertEquals(HomeState(HomeMode.FAILED, x, null, HomeAction.RETRY), state(x, Fault.ONE_OFF))
        assertEquals(HomeState(HomeMode.DOWN, x, null, HomeAction.RETRY), state(x, Fault.LASTING))
    }

    @Test
    fun anyOtherStatusIsConnecting() {
        assertEquals(HomeState(HomeMode.CONNECTING, x, null), state(x))
    }

    @Test
    fun anEndedSessionIsWaitingAgain() {
        assertEquals(HomeMode.WAITING, state(wording(R.string.status_ended)).mode)
    }

    @Test
    fun pairingShowsAsConnecting() {
        assertEquals(HomeState(HomeMode.CONNECTING, wording(R.string.pairing_with, "Dash"), null), state(pairing = "Dash"))
    }

    @Test
    fun setupIssuesWhileWaiting() {
        val home = state(setup = Loadable.Loaded(SetupIssue.blocking(listOf(SetupIssue.BLUETOOTH_OFF, SetupIssue.USB_DEBUGGING))))
        assertEquals(HomeMode.WAITING to "Setup needed", home.mode to home.headline.text(context))
        assertEquals("Bluetooth is off\nUSB debugging off", (home.hint as Hint.Text).text.text(context))
    }

    @Test
    fun blockedInputOnlyWarns() {
        assertEquals(state(), state(setup = Loadable.Loaded(SetupIssue.blocking(listOf(SetupIssue.INPUT_BLOCKED)))))
        assertEquals(
            state(setup = Loadable.Loaded(listOf(wording(SetupIssue.VPN.text)))),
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
            HomeState(HomeMode.PAUSED, wording(R.string.leaving_to_android_auto, left.address), null, HomeAction.USE_SLIPSTREAM),
            state(paused = true),
        )
        assertEquals("${left.address} using Android Auto", state(paused = true, projecting = true).headline.text(context))
    }

    @Test
    fun aDeviceWithoutCarPlayDoesnt() = assertNull(state(paused = true).action)

    @Test
    fun notListeningYetIsStarting() {
        assertEquals(HomeState(HomeMode.LOADING, SlipstreamService.STARTING, null), state(listening = Loadable.Loading))
    }

    @Test
    fun failingToListenIsAnErrorWithRetry() {
        assertEquals(
            HomeState(HomeMode.DOWN, stop.title, stop.reason, HomeAction.RETRY),
            state(listening = stopped),
        )
    }

    /** Bluetooth off or missing permissions, say. */
    @Test
    fun aSetupIssueExplainsNotListening() {
        assertEquals(wording(R.string.setup_needed), state(setup = a, listening = Loadable.Loading).headline)
    }

    /** Loading, then disabled, then not listening, then paused, then failed, then connecting, then pairing, then issues. */
    @Test
    fun precedence() {
        assertEquals(HomeMode.OFF, state(enabled = false, listening = stopped).mode)
        val fault = Fault.ONE_OFF
        assertEquals(stop.title, state(x, fault, true, setup = a, pairing = "p", listening = stopped).headline)
        assertEquals(HomeMode.LOADING, state(x, fault, true, setup = Loadable.Loading, enabled = false, pairing = "p").mode)
        assertEquals(HomeMode.OFF, state(x, fault, true, setup = a, enabled = false, pairing = "p").mode)
        assertEquals(HomeMode.PAUSED, state(x, fault, true, setup = a, pairing = "p").mode)
        assertEquals(HomeMode.FAILED, state(x, fault, false, setup = a, pairing = "p").mode)
        assertEquals(HomeState(HomeMode.CONNECTING, x, null), state(x, null, false, setup = a, pairing = "p"))
        assertEquals(HomeState(HomeMode.CONNECTING, wording(R.string.pairing_with, "p"), null), state(setup = a, pairing = "p"))
    }
}
