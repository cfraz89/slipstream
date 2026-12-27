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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.aa.AndroidAuto
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** iAP listeners, CarPlay device discovery and dialling. */
class Bluetooth(
    private val context: Context,
    private val handler: Handler,
    private val onIap: (BluetoothSocket) -> Unit,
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
        private const val RELISTEN_OFF_MS = 100L
        const val DISCOVERY_INTERVAL_MS = 15000L
        private const val PROBE_WAIT_MS = 10000L
        private val CAR_CLASSES = setOf(
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
        )
        private const val PROBE_RETRY_MS = 60000L
        private const val LE_SCAN_MS = 12000L

        /**
         * Scans only while a screen offers pairing; scanning costs battery and interrupts BT audio.
         * Counted, as a recreated remote starts before the old one stops.
         */
        private val remotesShown = AtomicInteger()
        val scanWanted get() = remotesShown.get() > 0

        fun remoteShown(shown: Boolean) {
            if (shown) remotesShown.incrementAndGet() else remotesShown.updateAndGet { maxOf(0, it - 1) }
        }

        var turn by shared { mutableStateOf<Turn>(Turn.Slipstream) }
            private set

        val ANDROID_AUTO: UUID = UUID.fromString("4de17a00-52cb-11e6-bdf4-0800200c9a66")
        /** How long a device found by a scan keeps the records up. */
        private const val SIGHTING_MS = 120_000L
        /** How long the pause outlasts the link or Android Auto; relinking to our records, a device dials CarPlay. */
        private const val HOLD_MS = 60_000L

        private const val CAR_CONNECTION = "content://androidx.car.app.connection"
        private const val CAR_CONNECTION_PROJECTION = 2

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
    private val dialled = ConcurrentHashMap.newKeySet<BluetoothSocket>()
    /** One dial at a time; [stop] closes its socket to abandon it. */
    private val dialLock = Any()
    private var dialling = false
    private var dialSocket: BluetoothSocket? = null
    /** Closed to stop their threads. */
    private val servers = ConcurrentHashMap.newKeySet<BluetoothServerSocket>()
    /** Car devices with a link up, paired or not. */
    private val links = ConcurrentHashMap.newKeySet<String>()
    /** When a scan last found a CarPlay device that isn't disabled. */
    @Volatile private var sightedAt = 0L
    @Volatile private var recordUp = true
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
        val listed = Devices.known(context, address)
        val services = services(adapter, address)
        return InRange(
            address,
            Standing.of(if (listed) Devices.enabled(context, address) else null, services),
            TakesAndroidAuto.of(Devices.androidAuto(context, address), services),
        )
    }

    private fun nextTurn(): Turn {
        held?.let { val next = it.next(System.currentTimeMillis(), projecting, HOLD_MS); if (next != it) hold(next) }
        val busy = Session.current != null || SystemClock.elapsedRealtime() - sightedAt < SIGHTING_MS
        return Turn.of(links.map(::inRange), held?.let { inRange(it.address) }, busy, projecting)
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
        projecting = now
        // It drops its link as it starts projecting over WiFi.
        if (projecting) (links + listOfNotNull(held?.address)).forEach { Devices.sawAndroidAuto(context, it, "projected") }
        val next = nextTurn()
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
        setLinked(null)
        val filter = IntentFilter().apply {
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
        // Listeners retry until the adapter is on.
        listen(IAP_DEVICE, IAP_NAME, onIap)
        listen(CARPLAY_DEVICE, CARPLAY_NAME, ::closeQuietly)
        findConnectedDevice(BluetoothProfile.HEADSET)
        findConnectedDevice(BluetoothProfile.A2DP)
        @Suppress("DEPRECATION")
        if (!adapter.isEnabled) adapter.enable()
    }

    /** Whether the phone opened this channel. */
    fun wasDialled(socket: BluetoothSocket) = dialled.remove(socket)

    /** A device already connected at startup gives no ACL broadcast. */
    private fun findConnectedDevice(profile: Int) {
        adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(which: Int, proxy: BluetoothProfile) {
                try {
                    for (device in proxy.connectedDevices) {
                        val target = isTarget(device)
                        if (target || advertisesAndroidAuto(device.uuids)) links.add(device.address)
                        if (!target) continue
                        noteAndroidAuto(device)
                        if (Devices.disabled(context, device.address)) {
                            onDeviceLinked(device)
                        } else if (lastLinked == null) {
                            Log.i(TAG, "Device ${device.address} is connected")
                            setLinked(device)
                        }
                    }
                    refreshRecord()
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
        synchronized(dialLock) {
            running = false
            dialSocket?.let(::closeQuietly)
        }
        turn = Turn.Slipstream
        try {
            context.unregisterReceiver(receiver)
        } catch (ignored: IllegalArgumentException) {
        }
        for (server in servers) {
            try {
                server.close()
            } catch (ignored: IOException) {
            }
        }
        servers.clear()
    }

    fun name(): String? = adapter.name

    /** What apps get for the phone's address. */
    fun placeholderAddress(): String? = adapter.address

    /** Re-registers whenever the adapter comes back. */
    private fun listen(uuid: UUID, name: String, onAccept: (BluetoothSocket) -> Unit) {
        val thread = Thread({
            /** Since when registering has failed with Bluetooth on. */
            var failingSince: Long? = null
            fun ended(e: Exception) {
                if (recordUp) Log.w(TAG, "$name listener ended: ${e.message}")
                val now = SystemClock.elapsedRealtime()
                failingSince = if (recordUp && adapter.isEnabled) failingSince ?: now else null
                listening(name, Listening.down(failingSince?.let { now - it }, e))
            }
            while (running) {
                if (!recordUp) {
                    try {
                        Thread.sleep(RELISTEN_OFF_MS)
                    } catch (e: InterruptedException) {
                        return@Thread
                    }
                    continue
                }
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
                if (!recordUp) continue
                try {
                    // After a Bluetooth cycle the device relinks within a second and won't dial in
                    // if our SDP record isn't back yet.
                    Thread.sleep(if (adapter.isEnabled) RELISTEN_DELAY_MS else RELISTEN_OFF_MS)
                } catch (e: InterruptedException) {
                    return@Thread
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
        if (adapter.isEnabled && !adapter.isDiscovering && probing == null && toProbe.isEmpty() &&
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

    /** Audio/video devices go first. */
    private fun queueProbe(device: BluetoothDevice, audioVideo: Boolean) {
        val last = probed[device.address]
        if (last != null && SystemClock.elapsedRealtime() - last < PROBE_RETRY_MS) return
        if (toProbe.any { it.address == device.address } || probing?.address == device.address) return
        if (audioVideo) toProbe.addFirst(device) else toProbe.addLast(device)
    }

    private fun probeNext() {
        if (probing != null || adapter.isDiscovering) return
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
        }
        Log.i(TAG, "Found device ${device.address} (${device.name}); offering to pair")
        nearby(device, NearbyDevice.State.UNPAIRED)
    }

    private fun nearby(device: BluetoothDevice, state: NearbyDevice.State) =
        NearbyDevices.put(NearbyDevice(device.address, SlipstreamService.name(device), state))

    /** While a [renew] has the device's link down. */
    @Volatile var renewing = false
        private set

    /** For a fresh iAP channel. On a thread, as it can take seconds; [done] runs on the handler. */
    fun renew(device: BluetoothDevice, done: (Boolean) -> Unit) {
        renewing = true
        Thread({
            val renewed = Shell.reconnectDevice(device.address)
            handler.post {
                renewing = false
                done(renewed)
            }
        }, "slipstream-renew").start()
    }

    /** For devices that won't dial in, as apps can't page them. */
    fun dial(device: BluetoothDevice) {
        synchronized(dialLock) {
            if (!running || dialling) return
            dialling = true
        }
        val thread = Thread({
            Log.i(TAG, "Dialling ${device.address}'s iAP service")
            var socket: BluetoothSocket? = null
            var handed = false
            try {
                adapter.cancelDiscovery()
                val created = device.createRfcommSocketToServiceRecord(IAP_ACCESSORY)
                socket = created
                synchronized(dialLock) {
                    if (!running) return@Thread
                    dialSocket = created
                }
                created.connect()
                synchronized(dialLock) {
                    if (!running) return@Thread
                    Log.i(TAG, "iAP channel dialled to ${device.address}")
                    dialled.add(created)
                    onIap(created)
                    handed = true
                }
            } catch (e: IOException) {
                Log.w(TAG, "Dialling ${device.address} failed: ${e.message}")
            } catch (e: SecurityException) {
                Log.w(TAG, "Dialling ${device.address} failed: ${e.message}")
            } finally {
                // A failed socket holds the channel until collected.
                if (!handed) socket?.let(::closeQuietly)
                synchronized(dialLock) {
                    dialSocket = null
                    dialling = false
                }
            }
        }, "slipstream-dial")
        thread.isDaemon = true
        thread.start()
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
        }

        private fun handle(intent: Intent) {
            // Re-made from the adapter, as one unparcelled from an intent carries the app's device.
            val device = intent.getParcelableExtra(
                BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
            )?.let { adapter.getRemoteDevice(it.address) }
            when (intent.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED -> device?.let {
                    if (intent.action == BluetoothDevice.ACTION_ACL_DISCONNECTED) {
                        links.remove(it.address)
                        if (it.address == (turn as? Turn.AndroidAuto)?.address) hold(Hold(it.address, System.currentTimeMillis() + HOLD_MS))
                    } else if (isTarget(it) || it.bluetoothClass?.deviceClass in CAR_CLASSES || advertisesAndroidAuto(it.uuids)) {
                        links.add(it.address)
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
                        if (isTarget(device) && Devices.disabled(context, device.address)) onDisabledFound(device)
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
                    when {
                        // Known devices are offered even when SDP comes back empty, as some always do.
                        inProfile(device) || hostsIap(eir) || Devices.known(context, device.address) -> offerPairing(device)
                        cls?.deviceClass in CAR_CLASSES -> {
                            // Likely a CarPlay device: stop the scan to probe it now.
                            queueProbe(device, true)
                            adapter.cancelDiscovery()
                        }
                        else -> queueProbe(device, cls?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO)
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
