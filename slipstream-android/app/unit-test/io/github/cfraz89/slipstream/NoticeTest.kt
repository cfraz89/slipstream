package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** The service notification, from the status and, outside a session, home's state. */
class NoticeTest {
    private val app = "Slipstream"

    private fun notice(home: HomeState, status: Status = Status("Connecting to Dash")) =
        Notice.of(video = null, app = app, status = status) { home }

    @Test
    fun startingDisplayUntilTheFirstReport() {
        val notice = Notice.of(video = Session.VideoState.STREAMING, app = app, status = Status("Streaming to Dash")) {
            throw AssertionError("home read in a session")
        }
        assertEquals(Notice(app, Hint.Text("Starting display"), listOf(NoticeAction.DISCONNECT), screen = RideScreen.Starting), notice)
    }

    @Test
    fun dashboardCoversTheActiveApp() {
        val seen = Seen(covered = true, recent = listOf("maps"))
        fun live(open: Boolean) = Notice.of(
            Session.VideoState.STREAMING, app, Status("Connected"), RideScreen.of(seen, open, false), { "Maps" },
        ) { error("No home") }
        assertEquals(Hint.Text("In Maps"), live(false).hint)
        assertEquals("maps", live(false).iconPackage)
        assertEquals(Hint.Text("In dashboard"), live(true).hint)
        assertEquals(null, live(true).iconPackage)
        assertEquals(RideScreen.Dashboard, RideScreen.of(Seen(), false, false))
    }

    @Test
    fun outsideASessionItMirrorsHome() {
        val home = HomeState(HomeMode.WAITING, "Setup needed", "A\nB")
        assertEquals(Notice("Setup needed", "A\nB", listOf(NoticeAction.STOP)), notice(home))
    }

    @Test
    fun aFailureOffersRetryAndStop() {
        val home = HomeState(HomeMode.FAILED, "Couldn't connect", null, HomeAction.RETRY)
        assertEquals(listOf(NoticeAction.RETRY, NoticeAction.STOP), notice(home, Status("Couldn't connect", true)).actions)
    }

    @Test
    fun itIsntReadyWhileLoading() {
        val loading = HomeState(HomeMode.LOADING, "", null)
        assertEquals(Hint.Text("Starting"), notice(loading, Status(SlipstreamService.WAITING)).hint)
        assertEquals(Hint.Text("Connecting to Dash"), notice(loading).hint)
    }

    @Test
    fun aDeviceLeftToAndroidAutoOffersSlipstreamAndStop() {
        val home = HomeState(HomeMode.PAUSED, "Leaving Dash to Android Auto", null, HomeAction.USE_SLIPSTREAM)
        assertEquals(listOf(NoticeAction.USE_SLIPSTREAM, NoticeAction.STOP), notice(home).actions)
    }

    @Test
    fun otherwiseOnlyStop() {
        for (mode in listOf(HomeMode.OFF, HomeMode.LOADING, HomeMode.WAITING, HomeMode.CONNECTING)) {
            assertEquals("$mode", listOf(NoticeAction.STOP), notice(HomeState(mode, "h", null)).actions)
        }
    }
}
