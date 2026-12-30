package io.github.cfraz89.slipstream

import android.os.Binder
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.aa.AndroidAuto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.concurrent.thread

/** The shell server's ways of blocking Android Auto, the fallback included. */
@RunWith(AndroidJUnit4::class)
class ShellBlockTest {
    private val phone = HomeDisplay()
    private val holder = Binder()

    @Before
    fun start() {
        assumeTrue("Android Auto installed", AndroidAuto.installed(phone.context))
        phone.startServer()
    }

    @After
    fun unblock() {
        Shell.unblockAndroidAuto(AndroidAutoBlock.DISABLE)
        Shell.unblockAndroidAuto(AndroidAutoBlock.BLUETOOTH)
    }

    @Test
    fun prefersBluetooth() = assertEquals(AndroidAutoBlock.BLUETOOTH, Shell.androidAutoBlock())

    @Test
    fun disablesAndEnablesAgain() {
        assertTrue(AndroidAuto.enabled(phone.context))
        assertEquals(true, Shell.blockAndroidAuto(AndroidAutoBlock.DISABLE, holder))
        assertFalse(AndroidAuto.enabled(phone.context))
        assertTrue("still listed", AndroidAuto.installed(phone.context))
        assertTrue(Shell.unblockAndroidAuto(AndroidAutoBlock.DISABLE))
        assertTrue(AndroidAuto.enabled(phone.context))
    }

    /** The delays span the block taking hold and the server returning. */
    @Test
    fun blockedAgainAfterAResetWhileBlocking() {
        for (delayMs in List(8) { 0L..5L }.flatten()) {
            val reset = thread {
                Thread.sleep(delayMs)
                Shell.setAppOp(AndroidAuto.PACKAGE, "BLUETOOTH_CONNECT", true)
            }
            assertEquals(true, Shell.blockAndroidAuto(AndroidAutoBlock.BLUETOOTH, holder))
            reset.join()
            phone.waitFor("Android Auto blocked, reset after $delayMs ms", 3_000) {
                "ignore" in phone.sh("appops get --uid ${AndroidAuto.PACKAGE} BLUETOOTH_CONNECT").lines().first()
            }
            assertTrue(Shell.unblockAndroidAuto(AndroidAutoBlock.BLUETOOTH))
        }
    }
}
