package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** The service notification, from the status and, outside a session, home's state. */
class NoticeTest {
    private val app = Wording.Plain("Slipstream")
    private val connecting = wording(R.string.status_connecting, "Dash")
    private val failed = wording(R.string.couldnt_connect, "Dash")

    private val inUse = Status(wording(R.string.status_in_use, "Dash"))

    private fun notice(home: HomeState, status: Status = Status(connecting)) =
        Notice.of(video = null, app = app, status = status) { home }

    @Test
    fun startingDisplayUntilTheFirstReport() {
        val notice = Notice.of(video = Session.VideoState.STREAMING, app = app, status = inUse) {
            throw AssertionError("home read in a session")
        }
        val starting = Hint.Text(wording(R.string.ride_starting))
        assertEquals(Notice(app, starting, listOf(NoticeAction.DISCONNECT), screen = RideScreen.Starting), notice)
    }

    @Test
    fun dashboardCoversTheActiveApp() {
        val seen = Seen(covered = true, recent = listOf("maps"))
        fun live(open: Boolean) = Notice.of(
            Session.VideoState.STREAMING, app, inUse, RideScreen.of(seen, open, false), { "Maps" },
        ) { error("No home") }
        assertEquals(Hint.Text(wording(R.string.ride_app, "Maps")), live(false).hint)
        assertEquals("maps", live(false).iconPackage)
        assertEquals(Hint.Text(wording(R.string.ride_dashboard)), live(true).hint)
        assertEquals(null, live(true).iconPackage)
        assertEquals(RideScreen.Dashboard, RideScreen.of(Seen(), false, false))
    }

    @Test
    fun outsideASessionItMirrorsHome() {
        val issues = Wording.Plain("A\nB")
        val home = HomeState(HomeMode.WAITING, wording(R.string.setup_needed), issues)
        assertEquals(Notice(wording(R.string.setup_needed), issues, listOf(NoticeAction.STOP)), notice(home))
    }

    @Test
    fun aFailureOffersRetryAndStop() {
        val home = HomeState(HomeMode.FAILED, failed, null, HomeAction.RETRY)
        assertEquals(listOf(NoticeAction.RETRY, NoticeAction.STOP), notice(home, Status(failed, Fault.ONE_OFF)).actions)
    }

    @Test
    fun itIsntReadyWhileLoading() {
        val loading = HomeState(HomeMode.LOADING, Wording.Plain(""), null)
        assertEquals(Hint.Text(SlipstreamService.STARTING), notice(loading, Status(SlipstreamService.WAITING)).hint)
        assertEquals(Hint.Text(connecting), notice(loading).hint)
    }

    @Test
    fun aDeviceLeftToAndroidAutoOffersSlipstreamAndStop() {
        val home = HomeState(HomeMode.PAUSED, wording(R.string.leaving_to_android_auto, "Dash"), null, HomeAction.USE_SLIPSTREAM)
        assertEquals(listOf(NoticeAction.USE_SLIPSTREAM, NoticeAction.STOP), notice(home).actions)
    }

    @Test
    fun otherwiseOnlyStop() {
        for (mode in listOf(HomeMode.OFF, HomeMode.LOADING, HomeMode.WAITING, HomeMode.CONNECTING)) {
            assertEquals("$mode", listOf(NoticeAction.STOP), notice(HomeState(mode, Wording.Plain("h"), null)).actions)
        }
    }
}
