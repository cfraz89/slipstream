package io.github.cfraz89.slipstream

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.ParcelUuid
import android.os.Parcelable
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.aa.AndroidAuto
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** iAP listeners, CarPlay device discovery and dialling. */
class Bluetooth(
    private val context: Context,
    private val handler: Handler,
    /** The device opened an iAP channel. */
    private val onOpened: (BluetoothSocket) -> Unit,
    private val onSpoken: (IapChannel) -> Unit,
    private val inSession: () -> Boolean,
    /** Links, bonds, services, the adapter or Android Auto changed. */
    private val onChanged: () -> Unit,
) {
    companion object {
        private const val TAG = "slipstream"

        val IAP_DEVICE: UUID = UUID.fromString("00000000-deca-fade-deca-deafdecacafe")
        val IAP_ACCESSORY: UUID = UUID.fromString("00000000-deca-fade-deca-deafdecacaff")
        /** Advertised only; devices check EIR for it while bonding. */
        val CARPLAY_DEVICE: UUID = UUID.fromString("2d8d2466-e14d-451c-88bc-7301abea291a")

        private const val IAP_NAME = "Wireless iAP"
        private const val CARPLAY_NAME = "CarPlay"

        private const val RELISTEN_DELAY_MS = 2000L
        private const val LAST_DEVICE = "last_unit"

        /** The last device to link, kept across restarts. */
        fun lastDevice(context: Context): String? = Profiles.global(context).getString(LAST_DEVICE, null)
        const val DISCOVERY_INTERVAL_MS = 15000L
        private const val PROBE_WAIT_MS = 10000L
        private const val PROBE_RETRY_MS = 60000L
        private const val LE_SCAN_MS = 12000L
        /** Devices that use a channel we dialled speak within half a second. */
        private const val SPEAK_MS = 3_000L
        private const val DROP_MS = 10_000L
        /** Lets the device reconnect first, as it would on its own. */
        private const val SETTLE_MS = 2_000L

        /**
         * Scans only while a screen offers pairing; scanning costs battery and interrupts BT audio.
         * Counted, as a recreated remote starts before the old one stops.
         */
        private var remotesShown by shared { mutableIntStateOf(0) }
        val scanWanted get() = remotesShown > 0

        @Synchronized
        fun remoteShown(shown: Boolean) {
            remotesShown = if (shown) remotesShown + 1 else maxOf(0, remotesShown - 1)
        }

        var turn by shared { mutableStateOf<Turn>(Turn.Slipstream) }
            private set

        /** Devices with a link up, paired or not. */
        var links by shared { mutableStateOf(emptySet<String>()) }
            private set

        @Synchronized
        private fun link(address: String, up: Boolean) {
            links = if (up) links + address else links - address
        }

        @Synchronized
        private fun unlinkAll() {
            links = emptySet()
        }

        val ANDROID_AUTO: UUID = UUID.fromString("4de17a00-52cb-11e6-bdf4-0800200c9a66")
        /** How long a device found by a scan keeps the records up. */
        private const val SIGHTING_MS = 120_000L
        /** How long the pause outlasts the link or Android Auto; relinking to our records, a device dials CarPlay. */
        private const val HOLD_MS = 60_000L

        private const val CAR_CONNECTION = "content://androidx.car.app.connection"
        private const val CAR_CONNECTION_PROJECTION = 2
        /** The Car App Library's, for [CAR_CONNECTION]. */
        private const val CAR_CONNECTION_UPDATED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"
        /** Without a change in themselves. */
        private val PASSING = setOf(BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_PAIRING_REQUEST)

        /** Android Auto projecting natively, over USB too, through the Car App Library's provider. */
        fun projecting(context: Context): Boolean {
            if (AndroidAuto.active) return false
            return try {
                context.contentResolver.query(Uri.parse(CAR_CONNECTION), arrayOf("CarConnectionState"), null, null, null)?.use {
                    it.moveToFirst() && it.getInt(0) == CAR_CONNECTION_PROJECTION
                } == true
            } catch (e: Exception) {
                false
            }
        }

        /**
         * Pinned to the phone: the app's own contexts follow it onto the session's [VirtualDevices] one,
         * whose id Bluetooth refuses once that's closed.
         */
        private fun adapterOf(context: Context): BluetoothAdapter =
            (if (Build.VERSION.SDK_INT >= 34) context.createDeviceContext(Context.DEVICE_ID_DEFAULT) else context)
                .getSystemService(BluetoothManager::class.java).adapter

        /** What the device at [address] last listed; none without the permission. */
        private fun services(adapter: BluetoothAdapter, address: String): List<UUID> = try {
            adapter.getRemoteDevice(address).uuids.orEmpty().map { it.uuid }
        } catch (e: SecurityException) {
            emptyList()
        }

        fun takesAndroidAuto(context: Context, address: String) =
            TakesAndroidAuto.of(Devices.androidAuto(context, address), services(adapterOf(context), address))

        fun name(context: Context, address: String): String = try {
            adapterOf(context).getRemoteDevice(address).name ?: address
        } catch (e: SecurityException) {
            address
        }

        fun hostsIap(uuids: Array<out Parcelable>?): Boolean =
            uuids?.any { it is ParcelUuid && it.uuid == IAP_ACCESSORY } == true

        fun closeQuietly(socket: BluetoothSocket) {
            try {
                socket.close()
            } catch (ignored: IOException) {
            }
        }
    }

    private val adapter: BluetoothAdapter = adapterOf(context)
    @Volatile private var lastLinked: BluetoothDevice? = null
    private var onDeviceLinked: (BluetoothDevice) -> Unit = {}

    /** Last SDP probe time per address. */
    private val probed = HashMap<String, Long>()
    private var probeUntil = 0L
    /** SDP waits behind a running inquiry, so devices are probed one at a time after it. */
    private val toProbe = ArrayDeque<BluetoothDevice>()
    private var probing: BluetoothDevice? = null
    private val probeTimeout = Runnable {
        probing?.let { Log.i(TAG, "No services from ${it.address} in time") }
        probing = null
        probeUntil = 0
        probeNext()
    }
    @Volatile private var running = false
    private enum class Opener { DEVICE, PHONE }

    /** For [running], [dialling] and adding to [channels]. */
    private val channelLock = Any()
    /** One at a time. Scans and probes wait for it, as they'd hold up its page. */
    @Volatile private var dialling = false
    /**
     * iAP channels open or being dialled. A spare one is left open, as the CFMOTO seems to drop its
     * channel when the other closes.
     */
    private val channels = ConcurrentHashMap<BluetoothSocket, Opener>()
    /** Closed to stop their threads. */
    private val servers = ConcurrentHashMap.newKeySet<BluetoothServerSocket>()
    /** When a scan last found a CarPlay device that isn't disabled. */
    @Volatile private var sightedAt = 0L
    private val listenLock = ReentrantLock()
    /** Signalled as [running], [recordUp] or the adapter's state changes. */
    private val listenChanged = listenLock.newCondition()
    @Volatile private var recordUp = true
        set(value) {
            field = value
            wakeListeners()
        }
    /** The hold survives restarts. */
    private val holds = HoldStore(context.getSharedPreferences("pause", Context.MODE_PRIVATE))
    /** The device left to Android Auto that last unlinked. */
    @Volatile private var held: Hold? = holds.read()

    private fun hold(hold: Hold?) {
        held = hold
        holds.write(hold)
    }

    val paused get() = !recordUp

    /** Each listener's state, by its service's name. */
    private val listening = HashMap<String, Loadable<Unit>>()

    private fun listening(name: String, state: Loadable<Unit>) = synchronized(listening) {
        if (!running) return
        listening[name] = state
        Listening.set(context, Listening.of(listening.values))
    }

    private fun inRange(address: String): InRange {
        val services = services(adapter, address)
        return InRange(
            address,
            Standing.of(Devices.use(context, address), services, once = Devices.isOnce(address)),
            TakesAndroidAuto.of(Devices.androidAuto(context, address), services),
        )
    }

    private fun sightingLeft() = sightedAt + SIGHTING_MS - SystemClock.elapsedRealtime()

    /** How long until [refreshRecord] is due with nothing else changing. */
    fun refreshIn(): Long? =
        sightingLeft().takeIf { it > 0 } ?: held?.takeUnless { projecting }?.let { it.until - System.currentTimeMillis() }

    /** [projected] at the last look or now, so a hold runs from when Android Auto stops. */
    private fun nextTurn(projected: Boolean): Turn {
        held?.let { val next = it.next(System.currentTimeMillis(), projected, HOLD_MS); if (next != it) hold(next) }
        return Turn.of(links.map(::inRange), held?.let { inRange(it.address) }, inSession() || sightingLeft() > 0, projecting)
    }

    private fun advertisesAndroidAuto(uuids: Array<out Parcelable>?) =
        uuids?.any { it is ParcelUuid && it.uuid == ANDROID_AUTO } == true

    private fun noteAndroidAuto(device: BluetoothDevice) {
        if (advertisesAndroidAuto(device.uuids)) Devices.sawAndroidAuto(context, device.address, "advertised")
    }

    @Volatile private var projecting = false

    /** Settles whose [turn] it is, and withdraws or restores the records to match. */
    @Synchronized
    fun refreshRecord() {
        val now = projecting(context)
        if (now != projecting) Log.i(TAG, "Android Auto ${if (now) "projecting" else "stopped"}; linked $links, held ${held?.address}")
        val projected = projecting || now
        projecting = now
        // It drops its link as it starts projecting over WiFi.
        if (projecting) (links + listOfNotNull(held?.address)).forEach { Devices.sawAndroidAuto(context, it, "projected") }
        val next = nextTurn(projected)
        if (next != turn) {
            Log.i(TAG, "Turn: $next")
            turn = next
            AndroidAutoBlocker.refresh(context)
        }
        val wanted = next.paused == null
        if (wanted == recordUp) return
        recordUp = wanted
        Log.i(TAG, if (wanted) "Restoring our CarPlay records" else "Withdrawing our CarPlay records")
        if (!wanted) {
            for (server in servers) {
                try {
                    server.close()
                } catch (ignored: IOException) {
                }
            }
        }
    }

    fun start() {
        running = true
        unlinkAll()
        setLinked(null)
        val filter = IntentFilter().apply {
            addAction(CAR_CONNECTION_UPDATED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_UUID)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            priority = IntentFilter.SYSTEM_HIGH_PRIORITY
        }
        context.registerReceiver(receiver, filter, null, handler, Context.RECEIVER_EXPORTED)
        // Listening means both are up.
        listOf(IAP_NAME, CARPLAY_NAME).forEach { listening(it, Loadable.Loading) }
        // Listeners wait until the adapter is on.
        listen(IAP_DEVICE, IAP_NAME, onOpened)
        listen(CARPLAY_DEVICE, CARPLAY_NAME, ::closeQuietly)
        findConnectedDevice(BluetoothProfile.HEADSET)
        findConnectedDevice(BluetoothProfile.A2DP)
        @Suppress("DEPRECATION")
        if (!adapter.isEnabled) adapter.enable()
    }

    /** A device already connected at startup gives no ACL broadcast. */
    private fun findConnectedDevice(profile: Int) {
        adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(which: Int, proxy: BluetoothProfile) {
                try {
                    for (device in proxy.connectedDevices) {
                        val target = isTarget(device)
                        if (target || advertisesAndroidAuto(device.uuids)) link(device.address, up = true)
                        if (!target) continue
                        noteAndroidAuto(device)
                        if (Devices.disabled(context, device.address)) {
                            onDeviceLinked(device)
                        } else if (lastLinked == null) {
                            Log.i(TAG, "Device ${device.address} is connected")
                            setLinked(device)
                        }
                    }
                    onChanged()
                } catch (e: SecurityException) {
                    Log.w(TAG, "Can't list connected devices: ${e.message}")
                }
                adapter.closeProfileProxy(which, proxy)
            }

            override fun onServiceDisconnected(which: Int) {}
        }, profile)
    }

    fun setOnDeviceLinked(listener: (BluetoothDevice) -> Unit) {
        onDeviceLinked = listener
    }

    private var onDisabledFound: (BluetoothDevice) -> Unit = {}

    /** A scan found a paired device that's disabled. */
    fun setOnDisabledFound(listener: (BluetoothDevice) -> Unit) {
        onDisabledFound = listener
    }

    private var onDeviceUnlinked: (BluetoothDevice) -> Unit = {}

    fun setOnDeviceUnlinked(listener: (BluetoothDevice) -> Unit) {
        onDeviceUnlinked = listener
    }

    /** The device on the link, enabled or not. */
    fun linked(): BluetoothDevice? = lastLinked

    fun stop() {
        synchronized(channelLock) {
            running = false
            closeChannels()
        }
        turn = Turn.Slipstream
        try {
            context.unregisterReceiver(receiver)
        } catch (ignored: IllegalArgumentException) {
        }
        // Queued there to run before the process exits.
        for (renewal in renewals) AccessoryWifi.afterShell { Shell.connectDevice(renewal.device.address) }
        for (server in servers) {
            try {
                server.close()
            } catch (ignored: IOException) {
            }
        }
        servers.clear()
        wakeListeners()
    }

    fun name(): String? = adapter.name

    /** What apps get for the phone's address. */
    fun placeholderAddress(): String? = adapter.address

    private val canListen get() = recordUp && adapter.isEnabled

    private fun wakeListeners() = listenLock.withLock { listenChanged.signalAll() }

    /** Waits until there's a record to register; false once stopped. */
    private fun awaitListen(): Boolean = listenLock.withLock {
        while (running && !canListen) listenChanged.await()
        running
    }

    /**
     * Re-registers as soon as the adapter comes back: the device relinks within a second, and won't
     * dial in without our SDP record.
     */
    private fun listen(uuid: UUID, name: String, onAccept: (BluetoothSocket) -> Unit) {
        val thread = Thread({
            /** Since when registering has failed with Bluetooth on. */
            var failingSince: Long? = null
            fun ended(e: Exception) {
                if (recordUp) Log.w(TAG, "$name listener ended: ${e.message}")
                val now = SystemClock.elapsedRealtime()
                failingSince = if (canListen) failingSince ?: now else null
                listening(name, Listening.down(failingSince?.let { now - it }, e))
            }
            while (true) {
                if (!canListen) {
                    failingSince = null
                    listening(name, Loadable.Loading)
                }
                if (!awaitListen()) break
                try {
                    adapter.listenUsingRfcommWithServiceRecord(name, uuid).use { server ->
                        servers.add(server)
                        Log.i(TAG, "Listening for $name")
                        failingSince = null
                        listening(name, Loadable.Loaded(Unit))
                        while (running && recordUp) {
                            val socket = server.accept()
                            Log.i(TAG, "$name connection from ${socket.remoteDevice}")
                            onAccept(socket)
                        }
                    }
                } catch (e: IOException) {
                    ended(e)
                } catch (e: SecurityException) {
                    ended(e)
                }
                // Nothing announces why registering failed with Bluetooth on.
                listenLock.withLock {
                    if (running && canListen) listenChanged.await(RELISTEN_DELAY_MS, TimeUnit.MILLISECONDS)
                }
            }
        }, "slipstream-$name")
        thread.isDaemon = true
        thread.start()
    }

    fun candidate(): BluetoothDevice? {
        if (!adapter.isEnabled) return null
        // The last to link is the one in range.
        lastLinked?.takeIf(::accepted)?.let { return it }
        val bonded = adapter.bondedDevices.filter(::accepted)
        // A device drops Bluetooth once CarPlay is on WiFi.
        val last = lastDevice(context)
        return bonded.firstOrNull { it.address == last } ?: bonded.firstOrNull { inProfile(it) } ?:
            bonded.firstOrNull { isTarget(it) }
    }

    private fun accepted(device: BluetoothDevice) = Profiles.accepts(context, device.address)

    private fun inProfile(device: BluetoothDevice) = Profiles.profileOf(context, device.address) != null

    /** Some devices hide iAP from SDP and call themselves headphones; once one has dialled us, it's [Devices.known]. */
    private fun isTarget(device: BluetoothDevice): Boolean =
        inProfile(device) || hostsIap(device.uuids) || Devices.known(context, device.address)

    /** For unbonded devices. */
    fun discover() {
        if (adapter.isEnabled && !dialling && !adapter.isDiscovering && probing == null && toProbe.isEmpty() &&
            SystemClock.elapsedRealtime() >= probeUntil
        ) {
            Log.i(TAG, "Scanning for devices")
            adapter.startDiscovery()
            startLeScan()
        }
    }

    fun stopDiscovery() {
        if (adapter.isDiscovering) adapter.cancelDiscovery()
        toProbe.clear()
        stopLeScan()
    }

    // Logs BLE advertisements, to find something a filtered background scan could match.
    private var leScanning = false
    private val leSeen = HashSet<String>()
    private val stopLe = Runnable { stopLeScan() }

    private val leCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val record = result.scanRecord ?: return
            val services = record.serviceUuids.orEmpty().joinToString()
            val data = record.serviceData.orEmpty().entries.joinToString { (k, v) -> "$k=${hex(v)}" }
            val makers = record.manufacturerSpecificData
            val maker = (0 until (makers?.size() ?: 0)).joinToString {
                "0x%04x=%s".format(makers!!.keyAt(it), hex(makers.valueAt(it)))
            }
            // Anonymous manufacturer-only beacons from phones and tags.
            if (services.isEmpty() && data.isEmpty() && record.deviceName == null) return
            // Once per device per scan; payloads rotate.
            if (!leSeen.add(result.device.address)) return
            Log.i(
                TAG,
                "BLE ${result.device.address} (${record.deviceName}) rssi ${result.rssi}, " +
                    "services [$services], service data [$data], manufacturer [$maker]",
            )
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "BLE scan failed: $errorCode")
            leScanning = false
        }
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    private fun startLeScan() {
        if (leScanning) return
        val scanner = adapter.bluetoothLeScanner ?: return
        leSeen.clear()
        try {
            scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), leCallback)
            leScanning = true
            handler.postDelayed(stopLe, LE_SCAN_MS)
        } catch (e: SecurityException) {
            Log.w(TAG, "No BLE scan: ${e.message}")
        }
    }

    private fun stopLeScan() {
        handler.removeCallbacks(stopLe)
        if (!leScanning) return
        leScanning = false
        try {
            adapter.bluetoothLeScanner?.stopScan(leCallback)
        } catch (ignored: SecurityException) {
        } catch (ignored: IllegalStateException) {
        }
    }

    private fun queueProbe(device: BluetoothDevice, first: Boolean) {
        val last = probed[device.address]
        if (last != null && SystemClock.elapsedRealtime() - last < PROBE_RETRY_MS) return
        if (toProbe.any { it.address == device.address } || probing?.address == device.address) return
        if (first) toProbe.addFirst(device) else toProbe.addLast(device)
    }

    private fun probeNext() {
        if (!running || dialling || probing != null || adapter.isDiscovering) return
        val device = toProbe.removeFirstOrNull() ?: return
        val now = SystemClock.elapsedRealtime()
        probed[device.address] = now
        probeUntil = now + PROBE_WAIT_MS
        probing = device
        Log.i(TAG, "Asking ${device.address} (${device.name}) for its services")
        handler.postDelayed(probeTimeout, PROBE_WAIT_MS)
        if (!device.fetchUuidsWithSdp()) probeTimeout.run()
    }

    /** The user pairs; two bonds at once fail both. */
    private fun offerPairing(device: BluetoothDevice) {
        if (!Devices.disabled(context, device.address)) {
            sightedAt = SystemClock.elapsedRealtime()
            refreshRecord()
            onChanged()
        }
        Log.i(TAG, "Found device ${device.address} (${device.name}); offering to pair")
        nearby(device, NearbyDevice.State.UNPAIRED)
    }

    private fun nearby(device: BluetoothDevice, state: NearbyDevice.State) =
        NearbyDevices.put(NearbyDevice(device.address, SlipstreamService.name(device), state))

    /** A [renew] under way. */
    private inner class Renewal(val device: BluetoothDevice, val done: (Boolean) -> Unit) {
        val stuck = Runnable {
            Log.w(TAG, "${device.address}'s link didn't drop")
            finish(false)
        }
        private var down = false

        fun drop() = shell({ Shell.disconnectDevice(device.address) }) { asked ->
            when {
                down -> {}
                !asked -> finish(false)
                !hasLink(device.address) -> dropped()
                else -> handler.postDelayed(stuck, DROP_MS)
            }
        }

        fun dropped() {
            if (down) return
            down = true
            handler.removeCallbacks(stuck)
            Log.i(TAG, "${device.address}'s link is down; reconnecting")
            handler.postDelayed({ shell({ Shell.connectDevice(device.address) }, ::finish) }, SETTLE_MS)
        }

        private fun finish(renewed: Boolean) {
            renewals.remove(this)
            done(renewed)
        }

        private fun shell(ask: () -> Boolean, then: (Boolean) -> Unit) = Thread({
            val answer = ask()
            handler.post { then(answer) }
        }, "slipstream-renew").start()
    }

    fun reconnects(device: BluetoothDevice) = Reconnects.byAndroid(services(adapter, device.address))

    private val renewals = mutableListOf<Renewal>()

    /** While a [renew] has the device's link down. */
    val renewing get() = renewals.isNotEmpty()

    /** For a fresh iAP channel. On the handler, as is [done]. */
    fun renew(device: BluetoothDevice, done: (Boolean) -> Unit) {
        Renewal(device, done).also { renewals += it }.drop()
    }

    /**
     * For devices that don't dial in. If the device doesn't speak on the channel, [onSilent] runs on
     * the handler and the channel stays open.
     */
    fun dial(device: BluetoothDevice, onSilent: () -> Unit = {}) {
        synchronized(channelLock) {
            if (!running || dialling) return
            dialling = true
        }
        val dialled = {
            dialling = false
            probeNext()
        }
        val silent = Runnable {
            Log.i(TAG, "${device.address} didn't use the channel we dialled")
            dialled()
            onSilent()
        }
        val thread = Thread({
            Log.i(TAG, "Dialling ${device.address}'s iAP service")
            var socket: BluetoothSocket? = null
            try {
                adapter.cancelDiscovery()
                val created = device.createRfcommSocketToServiceRecord(IAP_ACCESSORY)
                socket = created
                if (track(created, Opener.PHONE)) {
                    created.connect()
                    Log.i(TAG, "iAP channel dialled to ${device.address}")
                    handler.postDelayed(silent, SPEAK_MS)
                    val dropped = hear(created)
                    handler.post {
                        if (!handler.hasCallbacks(silent)) return@post
                        handler.removeCallbacks(silent)
                        if (dropped) silent.run() else dialled()
                    }
                    return@Thread
                }
            } catch (e: IOException) {
                Log.w(TAG, "Dialling ${device.address} failed: ${e.message}")
            } catch (e: SecurityException) {
                Log.w(TAG, "Dialling ${device.address} failed: ${e.message}")
            }
            // A failed socket holds the channel until collected.
            socket?.let(::close)
            handler.post(dialled)
        }, "slipstream-dial")
        thread.isDaemon = true
        thread.start()
    }

    /** Hands on a channel the device opened, once it speaks. */
    fun listenTo(socket: BluetoothSocket) {
        if (!track(socket, Opener.DEVICE)) return
        val thread = Thread({ hear(socket) }, "slipstream-iap-hear")
        thread.isDaemon = true
        thread.start()
    }

    /** Whether [device] has a channel open that it opened. */
    fun dialledIn(device: BluetoothDevice) =
        channels.any { (socket, opener) -> opener == Opener.DEVICE && socket.remoteDevice == device }

    fun close(socket: BluetoothSocket) {
        channels.remove(socket)
        closeQuietly(socket)
    }

    fun closeChannels() = channels.keys.toList().forEach(::close)

    private fun track(socket: BluetoothSocket, opener: Opener): Boolean = synchronized(channelLock) {
        if (running) channels[socket] = opener else closeQuietly(socket)
        running
    }

    /** Blocks until the device speaks or the channel closes; true if we weren't the one to close it. */
    private fun hear(socket: BluetoothSocket): Boolean {
        val input = try {
            spokenOn(socket.inputStream)
        } catch (ignored: IOException) {
            null
        }
        if (input != null) {
            onSpoken(IapChannel(socket, input))
            return false
        }
        closeQuietly(socket)
        return channels.remove(socket) != null
    }

    private fun setLinked(device: BluetoothDevice?) {
        lastLinked = device
        if (device != null) Profiles.global(context).edit().putString(LAST_DEVICE, device.address).apply()
        // A scan slows the device's SDP lookup and iAP setup.
        if (device != null) stopDiscovery()
        Profiles.global(context).edit().putBoolean("linked", device != null).apply()
    }

    fun isLinked(device: BluetoothDevice) = device == lastLinked

    /** Whether or not another linked since. */
    fun hasLink(address: String) = address in links

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            try {
                handle(intent)
            } catch (e: IllegalArgumentException) {
                // Samsung's stack can reject a device it just reported.
                Log.w(TAG, "Bluetooth ${intent.action} failed", e)
            }
            if (intent.action !in PASSING) onChanged()
        }

        private fun handle(intent: Intent) {
            // Re-made from the adapter, as one unparcelled from an intent carries the app's device.
            val device = intent.getParcelableExtra(
                BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
            )?.let { adapter.getRemoteDevice(it.address) }
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED -> device?.let {
                    if (intent.action == BluetoothDevice.ACTION_ACL_DISCONNECTED) {
                        link(it.address, up = false)
                        // Gone, unless a scan finds it again.
                        Sightings.forget(it.address)
                        renewals.filter { renewal -> renewal.device == it }.forEach(Renewal::dropped)
                        if (it.address == (turn as? Turn.AndroidAuto)?.address) hold(Hold(it.address, System.currentTimeMillis() + HOLD_MS))
                    } else if (isTarget(it) || ServiceProbe.isCar(it.bluetoothClass?.deviceClass) || advertisesAndroidAuto(it.uuids)) {
                        link(it.address, up = true)
                        noteAndroidAuto(it)
                    }
                    refreshRecord()
                }
            }
            when (intent.action) {
                // Dialling or cycling Bluetooth mid-pairing breaks it.
                BluetoothDevice.ACTION_ACL_CONNECTED -> if (device != null && isTarget(device) &&
                    device.bondState == BluetoothDevice.BOND_BONDED
                ) {
                    setLinked(device)
                    onDeviceLinked(device)
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> wakeListeners()
                // Bonded on a link that came up while pairing.
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (device != null &&
                    intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1) ==
                    BluetoothDevice.BOND_BONDED && isTarget(device)
                ) {
                    setLinked(device)
                    onDeviceLinked(device)
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> if (device != null) {
                    if (device == lastLinked) setLinked(null)
                    onDeviceUnlinked(device)
                }
                BluetoothDevice.ACTION_PAIRING_REQUEST -> if (device != null) {
                    Log.i(TAG, "Pairing request from ${device.address}; the user confirms it")
                    nearby(device, NearbyDevice.State.PAIRING)
                }
                // iAP is RFCOMM, and SDP on an LE-only device runs GATT discovery.
                BluetoothDevice.ACTION_FOUND -> {
                    if (device == null) return
                    if (device.bondState == BluetoothDevice.BOND_BONDED) {
                        if (!isTarget(device)) return
                        Log.i(TAG, "Found ${device.address} (${device.name}), paired")
                        Sightings.saw(device.address, SystemClock.elapsedRealtime())
                        if (Devices.disabled(context, device.address)) onDisabledFound(device)
                        return
                    }
                    if (device.bondState != BluetoothDevice.BOND_NONE ||
                        (device.type != BluetoothDevice.DEVICE_TYPE_CLASSIC && device.type != BluetoothDevice.DEVICE_TYPE_DUAL)
                    ) {
                        return
                    }
                    // EIR UUIDs. Many devices leave them empty.
                    val eir = device.uuids
                    val cls = intent.getParcelableExtra(BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
                    Log.i(
                        TAG,
                        "Found ${device.address} (${device.name}), class ${cls?.deviceClass?.let { "0x%04x".format(it) }}, " +
                            "EIR services ${eir?.contentToString() ?: "none"}",
                    )
                    // Known devices are offered even when SDP comes back empty, as some always do.
                    if (inProfile(device) || hostsIap(eir) || Devices.known(context, device.address)) {
                        offerPairing(device)
                        return
                    }
                    when (ServiceProbe.of(cls?.deviceClass, named = device.name != null)) {
                        ServiceProbe.NOW -> {
                            queueProbe(device, first = true)
                            adapter.cancelDiscovery()
                        }
                        ServiceProbe.FIRST -> queueProbe(device, first = true)
                        ServiceProbe.LAST -> queueProbe(device, first = false)
                        ServiceProbe.NEVER -> {}
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> probeNext()
                BluetoothDevice.ACTION_UUID -> {
                    if (device == null) return
                    val uuids = intent.getParcelableArrayExtra(BluetoothDevice.EXTRA_UUID)
                    Log.i(
                        TAG,
                        "Services of ${device.address}: " +
                            (uuids?.contentToString() ?: "none"),
                    )
                    if (advertisesAndroidAuto(uuids)) Devices.sawAndroidAuto(context, device.address, "advertised")
                    // They decide whether it needs Android Auto blocked.
                    if (Devices.enabled(context, device.address)) SetupNews.changed()
                    if (device.address == probing?.address) {
                        handler.removeCallbacks(probeTimeout)
                        probing = null
                        probeUntil = 0
                    }
                    if (device.bondState == BluetoothDevice.BOND_NONE && hostsIap(uuids)) {
                        offerPairing(device)
                    }
                    probeNext()
                }
            }
        }
    }
}
