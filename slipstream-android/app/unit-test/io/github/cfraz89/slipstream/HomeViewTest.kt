package io.github.cfraz89.slipstream

import io.github.cfraz89.slipstream.HomeView.Body
import io.github.cfraz89.slipstream.HomeView.ConnectionFailure
import io.github.cfraz89.slipstream.HomeView.Retry
import io.github.cfraz89.slipstream.HomeView.Top
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeViewTest {
    private val ready = Wording.Plain("Ready")
    private val hint = Wording.Plain("Hint")
    private val reason = Wording.Plain("No answer")
    private val dash = HomeDevice("AA:BB:CC:DD:EE:01", "Dash", DeviceIcon.BIKE, enabled = true)
    private val rows = DeviceRow.of(listOf(dash), emptyList(), emptySet())
    private val failure = ConnectionFailure(dash.address.lowercase(), reason)

    private fun view(
        mode: HomeMode = HomeMode.WAITING,
        setUp: Boolean = true,
        connecting: String? = null,
        failure: ConnectionFailure? = null,
        rows: List<DeviceRow> = this.rows,
    ) = HomeView.of(HomeState(mode, ready, hint), setUp, connecting, failure) { rows }

    @Test
    fun waitingListsTheDevicesInPlaceOfTheHint() {
        assertEquals(HomeView(Top.Headline(ready, null), Body.Devices(rows)), view())
        assertEquals(HomeView(Top.Headline(ready, hint), Body.Empty), view(rows = emptyList()))
    }

    @Test
    fun setupIssuesHaveTheDevicesPlace() {
        assertEquals(HomeView(Top.Headline(ready, null), Body.Empty), view(setUp = false))
    }

    @Test
    fun connectingHidesTheDevicesAndAnyFailure() {
        assertEquals(
            HomeView(Top.Headline(ready, null), Body.Connecting(dash.address)),
            view(HomeMode.CONNECTING, connecting = dash.address, failure = failure),
        )
    }

    @Test
    fun onlyTheDeviceBeingConnectedToHasTheLogosPlace() {
        assertEquals(DeviceIcon.BIKE, HomeView.deviceIcon(HomeMode.CONNECTING, dash.address.lowercase()) { rows })
        assertEquals(null, HomeView.deviceIcon(HomeMode.WAITING, dash.address) { rows })
        assertEquals(null, HomeView.deviceIcon(HomeMode.CONNECTING, null) { rows })
        assertEquals(null, HomeView.deviceIcon(HomeMode.CONNECTING, "AA:BB:CC:DD:EE:02") { rows })
    }

    @Test
    fun aFailedConnectionIsAboveTheDevicesAndRetriesItsDevice() {
        val retry = Retry.Device(rows.single(), DeviceAction.CONNECT)
        val failed = Top.Failed(wording(R.string.couldnt_connect, "Dash"), reason, retry, Fault.ONE_OFF)
        assertEquals(HomeView(failed, Body.Devices(rows)), view(failure = failure))
    }

    @Test
    fun aFailureOfADeviceThatsGoneIsntShown() {
        assertEquals(Top.Headline(ready, hint), view(failure = failure, rows = emptyList()).top)
    }

    @Test
    fun onlyALastingFailureTakesTheDevicesAway() {
        assertEquals(HomeView(Top.Failed(ready, hint, Retry.Service, Fault.ONE_OFF), Body.Devices(rows)), view(HomeMode.FAILED))
        assertEquals(HomeView(Top.Failed(ready, hint, Retry.Service, Fault.LASTING), Body.Empty), view(HomeMode.DOWN))
    }
}
