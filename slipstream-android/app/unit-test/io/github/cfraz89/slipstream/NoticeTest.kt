package io.github.cfraz89.slipstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** The service notification, from the status and, outside a session, home's state. */
class NoticeTest {
    private val app = Wording.Plain("Slipstream")
    private val connecting = wording(R.string.status_connecting, "Dash")
    private val failed = wording(R.string.couldnt_connect)

    private fun notice(home: HomeState, status: Status = Status(connecting)) =
        Notice.of(session = false, app = app, status = status) { home }

    @Test
    fun inASessionTheAppOverItsStatusWithDisconnect() {
        val streaming = wording(R.string.status_in_use, "Dash")
        val notice = Notice.of(session = true, app = app, status = Status(streaming)) {
            throw AssertionError("home read in a session")
        }
        assertEquals(Notice(app, streaming, listOf(NoticeAction.DISCONNECT)), notice)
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
        assertEquals(listOf(NoticeAction.RETRY, NoticeAction.STOP), notice(home, Status(failed, true)).actions)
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
