package io.github.cfraz89.slipstream

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupIssueTest {
    private fun recheck(vararg issues: SetupIssue) = SetupIssue.recheck(Loadable.Loaded(issues.asList()))

    @Test
    fun aFinishedSetupIsLeftAlone() = assertFalse(recheck())

    @Test
    fun whatAndroidAnnouncesIsWaitedFor() =
        assertFalse(recheck(SetupIssue.BLUETOOTH_OFF, SetupIssue.VPN, SetupIssue.TAILSCALE, SetupIssue.USB_DEBUGGING, SetupIssue.ANDROID_AUTO_MISSING))

    @Test
    fun aMissingServerIsTriedAgain() = assertTrue(recheck(SetupIssue.BLUETOOTH_OFF, SetupIssue.SERVER_STOPPED))

    @Test
    fun aRefusedGrantIsTriedAgain() = assertTrue(recheck(SetupIssue.SETTINGS_REFUSED))

    @Test
    fun anUnfinishedCheckIsRepeated() {
        assertTrue(SetupIssue.recheck(Loadable.Loading))
        assertTrue(SetupIssue.recheck(Loadable.Failed(IllegalStateException())))
    }
}
