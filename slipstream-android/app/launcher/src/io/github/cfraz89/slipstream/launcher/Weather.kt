package io.github.cfraz89.slipstream.launcher

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.Log
import io.github.cfraz89.slipstream.Loadable
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/** From Open-Meteo (no key), using coarse location only. */
object Weather {
    private const val TAG = "SlipstreamWeather"
    private const val FRESH_MS = 15 * 60 * 1000L
    private const val RETRY_MS = 30_000L
    private const val LOCATION_STALE_MS = 2 * 60 * 60 * 1000L
    /** Still good enough for temperature if no fresh fix comes. */
    private const val LOCATION_OLD_MS = 24 * 60 * 60 * 1000L
    private const val TIMEOUT_MS = 10_000
    private const val FIX_WAIT_MS = 10_000L

    data class Now(val temperature: Int, val unit: String)

    private var cached: Now? = null
    private var fetchedAt = 0L
    private val fixes = Executors.newSingleThreadExecutor()

    /** Cached for 15 minutes, and kept past that when a fetch fails. Blocks. */
    @Synchronized
    fun now(context: Context): Loadable<Now> {
        val fresh = SystemClock.elapsedRealtime() - fetchedAt < FRESH_MS
        cached?.takeIf { fresh }?.let { return Loadable.Loaded(it) }
        val location = location(context) ?: return stale(IOException("No location for the weather"))
        var error: Exception = IOException("No network with internet for the weather")
        // A VPN excluding the app refuses the socket.
        for (network in internet(context)) {
            try {
                return Loadable.Loaded(
                    fetch(network, location).also {
                        cached = it
                        fetchedAt = SystemClock.elapsedRealtime()
                    },
                )
            } catch (e: Exception) {
                Log.w(TAG, "No weather over network $network: ${e.message}")
                error = e
            }
        }
        return stale(error)
    }

    /** Until the weather goes stale, or a retry. */
    @Synchronized
    fun refreshIn(): Long = maxOf(RETRY_MS, if (cached == null) 0 else fetchedAt + FRESH_MS - SystemClock.elapsedRealtime())

    private fun stale(error: Exception): Loadable<Now> {
        Log.w(TAG, "No weather: ${error.message}")
        return cached?.let { Loadable.Loaded(it) } ?: Loadable.Failed(error)
    }

    /** A recent cached fix, else a new one, else an older cached one. */
    private fun location(context: Context): Location? {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) return null
        val manager = context.getSystemService(LocationManager::class.java)
        return try {
            val known = listOf(
                LocationManager.FUSED_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER,
            ).mapNotNull { manager.getLastKnownLocation(it) }
            fun freshest(age: Long) = known.filter { System.currentTimeMillis() - it.time < age }.maxByOrNull { it.time }
            freshest(LOCATION_STALE_MS) ?: currentFix(manager) ?: freshest(LOCATION_OLD_MS)
        } catch (e: SecurityException) {
            null
        }
    }

    /** Blocks. */
    private fun currentFix(manager: LocationManager): Location? {
        if (!manager.isProviderEnabled(LocationManager.FUSED_PROVIDER)) return null
        val latch = CountDownLatch(1)
        var fix: Location? = null
        val cancel = CancellationSignal()
        manager.getCurrentLocation(LocationManager.FUSED_PROVIDER, cancel, fixes) {
            fix = it
            latch.countDown()
        }
        if (!latch.await(FIX_WAIT_MS, TimeUnit.MILLISECONDS)) cancel.cancel()
        return fix
    }

    /**
     * Likeliest first: VPNs and restricted networks last. The process default can't be used: during
     * a session it's the device's WiFi.
     */
    fun internet(context: Context): List<Network> {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        @Suppress("DEPRECATION")
        val usable = connectivity.allNetworks.mapNotNull { network ->
            val caps = connectivity.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            ) return@mapNotNull null
            val rank = (if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) 0 else 2) +
                (if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)) 0 else 1)
            network to rank
        }
        return usable.sortedBy { it.second }.map { it.first }
    }

    private fun fetch(network: Network, location: Location): Now {
        val fahrenheit = Locale.getDefault().country in setOf("US", "LR", "MM")
        val url = URL(
            "https://api.open-meteo.com/v1/forecast" +
                "?latitude=%.2f&longitude=%.2f".format(Locale.ROOT, location.latitude, location.longitude) +
                "&current=temperature_2m" +
                if (fahrenheit) "&temperature_unit=fahrenheit" else "",
        )
        val connection = network.openConnection(url) as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val current = JSONObject(body).getJSONObject("current")
            return Now(current.getDouble("temperature_2m").roundToInt(), if (fahrenheit) "°F" else "°C")
        } finally {
            connection.disconnect()
        }
    }
}
