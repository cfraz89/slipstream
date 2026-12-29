package io.github.cfraz89.slipstream

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.MacAddress
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Handler
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Joins the accessory's AP and binds this process to it. Where the shell may switch networks it
 * becomes the primary network, keeping the radio on one channel; other traffic stays on mobile
 * data. Otherwise it's a local-only second network, which Android asks the user to approve.
 *
 * Used on the handler.
 */
class AccessoryWifi(context: Context, private val handler: Handler) {
    interface Result {
        /** [mac] is the phone's; null where Android hides it. */
        fun joined(iface: String, mac: String?)

        fun failed(reason: String)
    }

    /** A session waiting on the join. */
    private class Claim(val bssid: String?, val result: Result)

    private sealed interface Stage {
        /** The shell server is switching the phone over. */
        data object Switching : Stage

        /** Waiting for an address. [primary]: switched over, so to be switched back. */
        class Connecting(val callback: ConnectivityManager.NetworkCallback, val primary: Boolean) : Stage

        class Joined(val from: Connecting, val network: Network, val iface: String, val mac: String?) : Stage
    }

    /** [claim] is null until a session asks for it. */
    private class Attempt(val wifi: WifiDetails, var claim: Claim?) {
        /** Names it to the shell server, which outlives this process. */
        val token = SystemClock.elapsedRealtimeNanos()
        var stage: Stage = Stage.Switching
    }

    companion object {
        private const val TAG = "slipstream"
        private const val JOIN_TIMEOUT_MS = 30000
        private const val NEVER_UP = "the accessory's WiFi did not come up"

        /** Serial, so a leave never lands after the next join. */
        private val SHELL: ExecutorService = Executors.newSingleThreadExecutor()

        fun afterShell(then: Runnable) {
            SHELL.execute(then)
        }

        /** A crashed session may have left network switching locked. */
        fun reset() {
            SHELL.execute { Shell.leavePrimary(null) }
        }

        /** The accessory's AirPlay may be on IPv4 or IPv6 link-local. */
        private fun hasUsableAddress(link: LinkProperties) = link.linkAddresses.any {
            it.address is Inet4Address || it.address.isLinkLocalAddress
        }

        private fun sysfsMac(iface: String): String? = try {
            File("/sys/class/net/$iface/address").readText(Charsets.US_ASCII).trim()
        } catch (ignored: IOException) {
            null
        } catch (ignored: SecurityException) {
            null
        }

        private fun hardwareMac(iface: String): String? = try {
            NetworkInterface.getByName(iface)?.hardwareAddress?.joinToString(":") { "%02X".format(it) }
        } catch (ignored: SocketException) {
            null
        }
    }

    private val wifi = context.getSystemService(WifiManager::class.java)
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val savedMacs = SavedMacs(context)
    private var multicast: WifiManager.MulticastLock? = null
    private var locks = emptyList<WifiManager.WifiLock>()
    /** Read on [SHELL] too. */
    @Volatile private var attempt: Attempt? = null

    /** Whether the phone's WiFi is switched over, rather than joined alongside. */
    val primary: Boolean
        get() = when (val stage = attempt?.stage) {
            is Stage.Joined -> stage.from.primary
            is Stage.Connecting -> stage.primary
            Stage.Switching, null -> false
        }

    /** Whether Android still has the network joined. */
    val connected: Boolean
        get() = (attempt?.stage as? Stage.Joined)?.let { connectivity.getNetworkCapabilities(it.network) } != null

    /**
     * Starts a [join] ahead of its session, where that takes neither asking the user nor turning WiFi on.
     * Joins again if already on it: a device that restarted forgets the phone, which Android can miss.
     */
    fun joinEarly(details: WifiDetails) {
        val current = attempt
        if (current != null && (current.claim != null || current.wifi == details && current.stage == Stage.Switching)) return
        if (!wifi.isWifiEnabled) return
        leave()
        Log.i(TAG, "Joining $details as last time, ahead of the session")
        start(Attempt(details, null))
    }

    /** [result] is called once, on the handler. */
    fun join(details: WifiDetails, bssid: String?, result: Result) {
        val claim = Claim(bssid, result)
        val early = attempt?.takeIf { it.wifi == details }
        if (early == null) {
            if (attempt != null) Log.i(TAG, "The accessory's WiFi isn't the one being joined; joining $details")
            leave()
            @Suppress("DEPRECATION")
            if (!wifi.isWifiEnabled) wifi.isWifiEnabled = true
            start(Attempt(details, claim))
            return
        }
        early.claim = claim
        when (val stage = early.stage) {
            // The AP may not have been up when first asked for.
            Stage.Switching -> Shell.hurryPrimary(early.token)
            is Stage.Connecting -> {}
            is Stage.Joined -> handOver(claim, stage)
        }
    }

    private fun start(started: Attempt) {
        attempt = started
        val details = started.wifi
        SHELL.execute {
            if (attempt !== started) return@execute
            val outcome = Shell.joinPrimary(details, started.token)
            handler.post {
                if (attempt !== started) {
                    if (outcome == PrimaryJoin.JOINED) SHELL.execute { Shell.leavePrimary(details.ssid) }
                    return@post
                }
                when (outcome) {
                    PrimaryJoin.JOINED -> {
                        Log.i(TAG, "Switched the phone's WiFi over to ${details.ssid}")
                        request(
                            started,
                            NetworkRequest.Builder()
                                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                                .build(),
                            primary = true,
                        )
                    }
                    PrimaryJoin.TIMED_OUT, PrimaryJoin.ABANDONED -> fail(started, NEVER_UP)
                    PrimaryJoin.UNAVAILABLE -> when (val claim = started.claim) {
                        null -> attempt = null
                        else -> joinLocalOnly(started, claim.bssid)
                    }
                }
            }
        }
    }

    private fun joinLocalOnly(started: Attempt, bssid: String?) {
        val (ssid, passphrase) = started.wifi.run { ssid to passphrase }
        val spec = WifiNetworkSpecifier.Builder().setSsid(ssid)
        if (passphrase != null) spec.setWpa2Passphrase(passphrase)
        if (bssid != null) {
            try {
                val address = MacAddress.fromString(bssid)
                // The CFMOTO sends a multicast BSSID, which Android rejects in a request.
                if (address.addressType == MacAddress.TYPE_UNICAST) {
                    spec.setBssid(address)
                } else {
                    Log.w(TAG, "Ignoring the accessory's BSSID $bssid, which no AP has")
                }
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Ignoring the accessory's BSSID $bssid")
            }
        }
        Log.i(TAG, "Joining $ssid alongside the phone's own WiFi")
        request(
            started,
            NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(spec.build())
                .build(),
            primary = false,
        )
    }

    /** Held for the session, so the framework doesn't tear down a network without internet. */
    private fun request(started: Attempt, request: NetworkRequest, primary: Boolean) {
        val cb = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                check(started, network, caps, connectivity.getLinkProperties(network))
            }

            override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) {
                check(started, network, connectivity.getNetworkCapabilities(network), link)
            }

            override fun onUnavailable() {
                fail(started, NEVER_UP)
            }

            override fun onLost(network: Network) {
                Log.w(TAG, "Lost the accessory's WiFi")
                // So the session joins afresh.
                if (attempt === started && started.claim == null) leave()
            }
        }
        started.stage = Stage.Connecting(cb, primary)
        connectivity.requestNetwork(request, cb, handler, JOIN_TIMEOUT_MS)
    }

    private fun check(started: Attempt, network: Network, caps: NetworkCapabilities?, link: LinkProperties?) {
        val connecting = started.stage as? Stage.Connecting ?: return
        if (attempt !== started || caps == null || link == null) return
        val iface = link.interfaceName ?: return
        if (!hasUsableAddress(link)) return
        val mac = mac(iface, caps.transportInfo as? WifiInfo, started.wifi.ssid, connecting.primary)
        val joined = Stage.Joined(connecting, network, iface, mac)
        started.stage = joined
        Log.i(TAG, "On the accessory's WiFi: $iface ${mac ?: "address hidden"}")
        started.claim?.let { handOver(it, joined) }
    }

    /** Randomised per network. The WiFi service only answers the shell for the phone's main one. */
    private fun mac(iface: String, info: WifiInfo?, ssid: String, primary: Boolean): String? {
        val lookup = MacLookup.through(
            "sysfs" to { sysfsMac(iface) },
            "app" to { info?.macAddress },
            "interface" to { hardwareMac(iface) },
            "service" to { Shell.wifiMac(ssid.takeUnless { primary }) },
            "dump" to { Shell.interfaceMac(iface) },
            "saved" to { savedMacs.of(ssid) },
        )
        Reports.log("Phone's WiFi address, ${if (primary) "primary" else "second"} network: ${lookup.summary()}")
        lookup.real?.let { savedMacs.save(ssid, it) }
        return lookup.real
    }

    private fun handOver(claim: Claim, on: Stage.Joined) {
        connectivity.bindProcessToNetwork(on.network)
        releaseLocks()
        multicast = wifi.createMulticastLock("slipstream").also { it.acquire() }
        // No power save while streaming: low latency needs the screen on, high performance doesn't.
        @Suppress("DEPRECATION")
        locks = listOf(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, WifiManager.WIFI_MODE_FULL_HIGH_PERF).map { mode ->
            wifi.createWifiLock(mode, "slipstream").apply { setReferenceCounted(false); acquire() }
        }
        claim.result.joined(on.iface, on.mac)
    }

    private fun fail(failed: Attempt, reason: String) {
        if (attempt !== failed) return
        Log.w(TAG, "WiFi join failed: $reason")
        leave()
        failed.claim?.result?.failed(reason)
    }

    private fun releaseLocks() {
        multicast?.release()
        multicast = null
        locks.forEach { it.release() }
        locks = emptyList()
    }

    /** Leaves unless another session has claimed the WiFi since [result]'s did. */
    fun leave(result: Result) {
        if (attempt?.claim?.result === result) leave()
    }

    /** Leaves an early join no session has claimed. */
    fun leaveUnclaimed() {
        if (attempt?.claim == null) leave()
    }

    /** Releasing the request drops the connection. */
    fun leave() {
        val left = attempt
        attempt = null
        connectivity.bindProcessToNetwork(null)
        releaseLocks()
        val connecting = when (val stage = left?.stage) {
            null -> return
            // The shell server switches back itself.
            Stage.Switching -> return Shell.abandonPrimary(left.token)
            is Stage.Connecting -> stage
            is Stage.Joined -> stage.from
        }
        connectivity.unregisterNetworkCallback(connecting.callback)
        if (connecting.primary) SHELL.execute { Shell.leavePrimary(left.wifi.ssid) }
    }
}
