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
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * The weather where the phone is, from Open-Meteo (free, no key): the air temperature the head
 * unit doesn't show, and a word for the sky. Approximate location only, and not at all without the
 * permission.
 */
object Weather {
    private const val TAG = "SlipstreamWeather"
    private const val FRESH_MS = 15 * 60 * 1000L
    private const val LOCATION_STALE_MS = 2 * 60 * 60 * 1000L
    /** An older fix than [LOCATION_STALE_MS] is still near enough for the temperature, failing a new one. */
    private const val LOCATION_OLD_MS = 24 * 60 * 60 * 1000L
    private const val TIMEOUT_MS = 10_000
    private const val FIX_WAIT_MS = 10_000L

    data class Now(val temperature: Int, val unit: String, val sky: String, val icon: Int)

    private var cached: Now? = null
    private var fetchedAt = 0L
    private val fixes = Executors.newSingleThreadExecutor()

    /** The current weather, fetched at most every quarter hour. Blocks: off the main thread. */
    @Synchronized
    fun now(context: Context): Now? {
        val fresh = SystemClock.elapsedRealtime() - fetchedAt < FRESH_MS
        if (cached != null && fresh) return cached
        val location = location(context) ?: return cached.also { Log.w(TAG, "No location for the weather") }
        val networks = internet(context)
        if (networks.isEmpty()) Log.w(TAG, "No network with internet for the weather")
        // A network the app may not use - a VPN that excludes it, say - refuses the socket: the next is tried.
        for (network in networks) {
            try {
                return fetch(network, location).also {
                    cached = it
                    fetchedAt = SystemClock.elapsedRealtime()
                }
            } catch (e: Exception) {
                Log.w(TAG, "No weather over network $network: ${e.message}")
            }
        }
        return cached
    }

    /**
     * Roughly where the phone is: the freshest recent fix any provider has, else a new one, else
     * an older fix.
     */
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

    /** A new fix from the fused provider, waited for. */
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
     * The networks with internet, the likeliest to work first: not a VPN, which may exclude the app,
     * nor a restricted one. Not the process default: during a session the app is bound to the head
     * unit's WiFi, which has none.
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
                "&current=temperature_2m,weather_code" +
                if (fahrenheit) "&temperature_unit=fahrenheit" else "",
        )
        val connection = network.openConnection(url) as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val current = JSONObject(body).getJSONObject("current")
            val code = current.getInt("weather_code")
            return Now(
                temperature = current.getDouble("temperature_2m").roundToInt(),
                unit = if (fahrenheit) "°F" else "°C",
                sky = sky(code),
                icon = icon(code),
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun icon(code: Int): Int = when (code) {
        0, 1 -> R.drawable.ic_weather_sun
        2 -> R.drawable.ic_weather_partly
        45, 48 -> R.drawable.ic_weather_fog
        in 51..67, in 80..82 -> R.drawable.ic_weather_rain
        in 71..77, 85, 86 -> R.drawable.ic_weather_snow
        in 95..99 -> R.drawable.ic_weather_storm
        else -> R.drawable.ic_weather_cloud
    }

    /** WMO weather interpretation codes, as Open-Meteo gives them. */
    private fun sky(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow showers"
        in 95..99 -> "Thunderstorm"
        else -> ""
    }
}
