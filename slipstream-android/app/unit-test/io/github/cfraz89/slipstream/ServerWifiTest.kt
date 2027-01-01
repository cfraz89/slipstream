package io.github.cfraz89.slipstream

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ServerWifiTest {
    @Test
    fun theDevicesWifiNeedsNoInternet() {
        val request = ServerWifi.request
        assertTrue(request.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
        assertFalse(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
        assertFalse(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
    }

    @Test
    fun oneCallbackWhileWaitingAndNoLateStarts() {
        val manager = RuntimeEnvironment.getApplication().getSystemService(ConnectivityManager::class.java)
        val network = ShadowNetwork.newInstance(1)
        var starts = 0
        val wifi = ServerWifi(manager, Handler(Looper.getMainLooper())) { starts++ }
        wifi.watch(true)
        wifi.watch(true)
        val first = shadowOf(manager).networkCallbacks.single()
        first.onAvailable(network)
        assertEquals(1, starts)
        wifi.watch(false)
        wifi.watch(false)
        assertTrue(shadowOf(manager).networkCallbacks.isEmpty())
        wifi.watch(true)
        first.onAvailable(network)
        assertEquals(1, starts)
        shadowOf(manager).networkCallbacks.single().onAvailable(network)
        assertEquals(2, starts)
        wifi.watch(false)
    }
}
