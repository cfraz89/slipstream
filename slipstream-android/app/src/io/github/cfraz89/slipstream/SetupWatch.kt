package io.github.cfraz89.slipstream

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.PatternMatcher
import android.provider.Settings
import io.github.cfraz89.slipstream.aa.AndroidAuto
import java.util.concurrent.CopyOnWriteArraySet

/** Changes within the app to what [SetupIssue.of] reads. */
object SetupNews {
    /** Called on any thread. */
    val listeners = CopyOnWriteArraySet<() -> Unit>()

    fun changed() = listeners.forEach { it() }
}

/** Runs [check] on [handler] at the start and whenever what [SetupIssue.of] reads, or a bond, may have changed. */
class SetupWatch(context: Context, private val handler: Handler, private val check: () -> Unit) {
    /** Outlives a service that stops this after its onDestroy. */
    private val context = context.applicationContext

    private companion object {
        /** Gathers a burst of changes into one check. */
        const val GATHER_MS = 100L
        val SETTINGS = listOf(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, Settings.Global.ADB_ENABLED, ServerStarter.ADB_WIFI)
        /** Written by the service as it goes. */
        val UNRELATED = setOf("status", "retryable", BlockAndroidAutoSwitch.LEFT_BLOCKED)
    }

    private var started = false
    private val changed = Runnable { check() }
    private val recheck = Runnable { check() }

    private fun soon() {
        handler.removeCallbacks(changed)
        handler.postDelayed(changed, GATHER_MS)
    }

    private val news: () -> Unit = ::soon

    private val prefs = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key !in UNRELATED) soon() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = soon()
    }

    private val settings = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = soon()
    }

    private val network = object : ConnectivityManager.NetworkCallback() {
        private var vpn: Boolean? = null

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val now = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            if (now != vpn) soon()
            vpn = now
        }

        override fun onLost(network: Network) {
            vpn = null
            soon()
        }
    }

    /** On [handler]'s thread, as is [stop]. */
    fun start() {
        if (started) return
        started = true
        SetupNews.listeners += news
        Profiles.global(context).registerOnSharedPreferenceChangeListener(prefs)
        val bluetooth = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply {
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        val androidAuto = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
            addDataSchemeSpecificPart(AndroidAuto.PACKAGE, PatternMatcher.PATTERN_LITERAL)
        }
        listOf(bluetooth, androidAuto).forEach { context.registerReceiver(receiver, it, null, handler, Context.RECEIVER_EXPORTED) }
        SETTINGS.forEach { context.contentResolver.registerContentObserver(Settings.Global.getUriFor(it), false, settings) }
        context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network, handler)
        check()
    }

    fun stop() {
        if (!started) return
        started = false
        SetupNews.listeners -= news
        Profiles.global(context).unregisterOnSharedPreferenceChangeListener(prefs)
        context.unregisterReceiver(receiver)
        context.contentResolver.unregisterContentObserver(settings)
        context.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        handler.removeCallbacks(changed)
        handler.removeCallbacks(recheck)
    }

    /** One more check in [delayMs], in place of any set before; none where null. */
    fun recheckIn(delayMs: Long?) {
        handler.removeCallbacks(recheck)
        if (started && delayMs != null) handler.postDelayed(recheck, delayMs)
    }
}
