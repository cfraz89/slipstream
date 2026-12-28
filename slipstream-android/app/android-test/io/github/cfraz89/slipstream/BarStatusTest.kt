package io.github.cfraz89.slipstream

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BarStatusTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @After
    fun realBattery() = sh("dumpsys battery reset")

    @Test
    fun followsTheBattery() = runBlocking {
        sh("dumpsys battery set level 61")
        withTimeout(WAIT_MS) {
            val watching = CompletableDeferred<Unit>()
            val unplugged = async(Dispatchers.Default) {
                Navbar.statuses(instrumentation.targetContext)
                    .onEach { if (it.battery == 61) watching.complete(Unit) }
                    .first { it.battery == 37 && !it.charging }
            }
            watching.await()
            sh("dumpsys battery unplug")
            sh("dumpsys battery set level 37")
            unplugged.await()
        }
        Unit
    }

    private fun sh(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
    }

    private companion object {
        const val WAIT_MS = 10_000L
    }
}
