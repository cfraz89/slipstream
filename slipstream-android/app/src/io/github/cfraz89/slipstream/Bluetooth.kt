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
import android.os.Handler
import android.os.ParcelUuid
import android.os.Parcelable
import android.os.SystemClock
import android.util.Log
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The Bluetooth side a phone shows a CarPlay unit: discoverable, the iAP service the head unit dials in
 * on, and paging the head unit to get it to dial. How much of that happens without asking is up to the
 * [Variant].
 */
class Bluetooth(
    private val context: Context,
    private val handler: Handler,
    private val onIap: (BluetoothSocket) -> Unit,
) {
    companion object {
        private const val TAG = "slipstream"

        val IAP_DEVICE: UUID = UUID.fromString("00000000-deca-fade-deca-deafdecacafe")
        val IAP_ACCESSORY: UUID = UUID.fromString("00000000-deca-fade-deca-deafdecacaff")
        /** Only advertised: units look for it in EIR while bonding. */
        val CARPLAY_DEVICE: UUID = UUID.fromString("2d8d2466-e14d-451c-88bc-7301abea291a")

        private const val RELISTEN_DELAY_MS = 2000L
        private const val RELISTEN_OFF_MS = 100L
        const val DISCOVERY_INTERVAL_MS = 15000L
        private const val PROBE_WAIT_MS = 10000L
        /** The device classes head units report. */
        private val CAR_CLASSES = setOf(
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
        )
        private const val PROBE_RETRY_MS = 60000L
        private const val LE_SCAN_MS = 12000L

        /**
         * Where Slipstream can't page (a phone): a screen's asking for nearby unpaired head units, to
         * offer pairing with. Scanning is kept to while it's showing, since it costs battery and
         * interrupts Bluetooth audio.
         */
        @Volatile var scanWanted = false

        fun hostsIap(uuids: Array<out Parcelable>?): Boolean =
            uuids?.any { it is ParcelUuid && it.uuid == IAP_ACCESSORY } == true

        fun closeQuietly(socket: BluetoothSocket) {
            try {
                socket.close()
            } catch (ignored: IOException) {
            }
        }
    }

    private val adapter: BluetoothAdapter =
        context.getSystemService(BluetoothManager::class.java).adapter
    @Volatile private var lastLinked: BluetoothDevice? = null
    /** The head unit's link has just come up: when it dials iAP, if it is going to. */
    private var onUnitLinked: (BluetoothDevice) -> Unit = {}

    /** When each device was last asked for its services. */
    private val probed = HashMap<String, Long>()
    /** Discovery holds off until then, while a probe is out. */
    private var probeUntil = 0L
    /**
     * Unpaired devices a scan found, to ask for their services once it ends, one at a time: the
     * stack defers SDP behind a running inquiry, and stopping the inquiry for the first device
     * found would leave the rest unseen.
     */
    private val toProbe = ArrayDeque<BluetoothDevice>()
    /** The device asked for its services, until it answers or [PROBE_WAIT_MS] passes. */
    private var probing: BluetoothDevice? = null
    private val probeTimeout = Runnable {
        probing?.let { Log.i(TAG, "No services from ${it.address} in time") }
        probing = null
        probeUntil = 0
        probeNext()
    }
    @Volatile private var running = false
    private val dialled = ConcurrentHashMap.newKeySet<BluetoothSocket>()
    /** Open listening sockets, closed to stop their threads. */
    private val servers = ConcurrentHashMap.newKeySet<BluetoothServerSocket>()

    fun start() {
        running = true
        setLinked(null)
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_PAIRING_REQUEST)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_UUID)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            priority = IntentFilter.SYSTEM_HIGH_PRIORITY
        }
        context.registerReceiver(receiver, filter, null, handler, Context.RECEIVER_EXPORTED)
        // The listeners retry until the adapter is on, which a user may still have to do.
        listen(IAP_DEVICE, "Wireless iAP", onIap)
        listen(CARPLAY_DEVICE, "CarPlay", ::closeQuietly)
        findConnectedUnit(BluetoothProfile.HEADSET)
        findConnectedUnit(BluetoothProfile.A2DP)
        @Suppress("DEPRECATION")
        if (adapter.isEnabled) Variant.makeDiscoverable(adapter) else adapter.enable()
    }

    /** Whether we opened this channel rather than the head unit. */
    fun wasDialled(socket: BluetoothSocket) = dialled.remove(socket)

    /**
     * A unit already connected when slipstream starts, through the phone's own profiles: there is no
     * link-up to learn it from, and it's the one in range.
     */
    private fun findConnectedUnit(profile: Int) {
        adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(which: Int, proxy: BluetoothProfile) {
                try {
                    for (device in proxy.connectedDevices) {
                        if (lastLinked == null && isTarget(device)) {
                            Log.i(TAG, "Head unit ${device.address} is connected")
                            setLinked(device)
                        }
                    }
                } catch (e: SecurityException) {
                    Log.w(TAG, "Can't list connected devices: ${e.message}")
                }
                adapter.closeProfileProxy(which, proxy)
            }

            override fun onServiceDisconnected(which: Int) {}
        }, profile)
    }

    fun setOnUnitLinked(listener: (BluetoothDevice) -> Unit) {
        onUnitLinked = listener
    }

    /** Withdraw the services and stop listening, so a later start can register them again. */
    fun stop() {
        running = false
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

    fun address(): String? = Variant.bluetoothAddress(context, adapter)

    /** Accepts on [uuid] until the adapter goes away, then again once it is back. */
    private fun listen(uuid: UUID, name: String, onAccept: (BluetoothSocket) -> Unit) {
        val thread = Thread({
            while (running) {
                try {
                    adapter.listenUsingRfcommWithServiceRecord(name, uuid).use { server ->
                        servers.add(server)
                        Log.i(TAG, "Listening for $name")
                        while (running) {
                            val socket = server.accept()
                            Log.i(TAG, "$name connection from ${socket.remoteDevice}")
                            onAccept(socket)
                        }
                    }
                } catch (e: IOException) {
                    Log.w(TAG, "$name listener ended: ${e.message}")
                } catch (e: SecurityException) {
                    Log.w(TAG, "$name listener ended: ${e.message}")
                }
                try {
                    // Bluetooth cycled to renew a link: a unit relinks within a second of it coming
                    // back and looks for our record straight away, and doesn't dial in if it's missing.
                    Thread.sleep(if (adapter.isEnabled) RELISTEN_DELAY_MS else RELISTEN_OFF_MS)
                } catch (e: InterruptedException) {
                    return@Thread
                }
            }
        }, "slipstream-$name")
        thread.isDaemon = true
        thread.start()
    }

    /** The configured unit, or else any bonded one that hosts iAP. */
    fun headUnit(): BluetoothDevice? {
        if (!adapter.isEnabled) return null
        // Of several paired units, the one whose link came up last is the one that's here.
        lastLinked?.takeIf(::accepted)?.let { return it }
        val bonded = adapter.bondedDevices.filter(::accepted)
        return bonded.firstOrNull { inProfile(it) } ?: bonded.firstOrNull { isTarget(it) }
    }

    /** Not a unit whose profile is disabled. */
    private fun accepted(device: BluetoothDevice) = Profiles.accepts(context, device.address)

    private fun inProfile(device: BluetoothDevice) = Profiles.profileOf(context, device.address) != null

    /** A head unit: one a profile has, or any that hosts iAP, which the default profile takes. */
    private fun isTarget(device: BluetoothDevice): Boolean = inProfile(device) || hostsIap(device.uuids)

    /** Look for an unbonded unit to pair with. */
    fun discover() {
        if (adapter.isEnabled && !adapter.isDiscovering && probing == null && toProbe.isEmpty() &&
            SystemClock.elapsedRealtime() >= probeUntil
        ) {
            Log.i(TAG, "Scanning for head units")
            adapter.startDiscovery()
            startLeScan()
        }
    }

    fun stopDiscovery() {
        if (adapter.isDiscovering) adapter.cancelDiscovery()
        toProbe.clear()
        stopLeScan()
    }

    // Logs what head units advertise over BLE, for a possible filtered background scan.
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
            // Skips the anonymous manufacturer-only beacons phones and tags send.
            if (services.isEmpty() && data.isEmpty() && record.deviceName == null) return
            // Once per device per scan: rotating payloads would otherwise flood logcat.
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
        } catch (e: SecurityException) {
        } catch (e: IllegalStateException) {
        }
    }

    /**
     * A device the scan found, to ask for its services once the scan ends: an audio/video one,
     * as head units are, ahead of the rest. One asked recently is left out.
     */
    private fun queueProbe(device: BluetoothDevice, audioVideo: Boolean) {
        val last = probed[device.address]
        if (last != null && SystemClock.elapsedRealtime() - last < PROBE_RETRY_MS) return
        if (toProbe.any { it.address == device.address } || probing?.address == device.address) return
        if (audioVideo) toProbe.addFirst(device) else toProbe.addLast(device)
    }

    /** The next device found asked for its services; a new scan waits until the last has answered. */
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

    /**
     * Only where no one is at a screen to pair (the platform build): on a phone the user pairs,
     * and a second bond started alongside theirs fails both.
     */
    private fun pair(device: BluetoothDevice) {
        if (!Variant.canPage()) {
            Log.i(TAG, "Found head unit ${device.address} (${device.name}); offering to pair")
            Variant.carPlayFound(device)
            return
        }
        Log.i(TAG, "Found head unit ${device.address} (${device.name}); pairing")
        adapter.cancelDiscovery()
        device.createBond()
    }

    /** Drop any link and page again, so the head unit offers a fresh iAP channel. */
    fun relink(device: BluetoothDevice) {
        Log.i(TAG, "Relinking ${device.address}")
        when {
            !Variant.canPage() -> Variant.cycleBluetooth()
            Variant.isConnected(device) -> {
                Variant.disconnect(device)
                handler.postDelayed({ Variant.connect(device) }, 1000)
            }
            else -> Variant.connect(device)
        }
    }

    /**
     * Open the head unit's own iAP service, for where it won't dial us and we can't page it. The
     * channel is handed on as if the head unit had dialled.
     */
    fun dial(device: BluetoothDevice) {
        val thread = Thread({
            Log.i(TAG, "Dialling ${device.address}'s iAP service")
            try {
                adapter.cancelDiscovery()
                val socket = device.createRfcommSocketToServiceRecord(IAP_ACCESSORY)
                socket.connect()
                Log.i(TAG, "iAP channel dialled to ${device.address}")
                dialled.add(socket)
                onIap(socket)
            } catch (e: IOException) {
                Log.w(TAG, "Dialling ${device.address} failed: ${e.message}")
            } catch (e: SecurityException) {
                Log.w(TAG, "Dialling ${device.address} failed: ${e.message}")
            }
        }, "slipstream-dial")
        thread.isDaemon = true
        thread.start()
    }

    private fun setLinked(device: BluetoothDevice?) {
        lastLinked = device
        // A scan slows the unit's service lookup and iAP channel on the link just up.
        if (device != null) stopDiscovery()
        Variant.onLinked(context, device != null)
    }

    /** The head unit's link is up, as far as an app can tell. */
    fun isLinked(device: BluetoothDevice) = device == lastLinked

    fun page(device: BluetoothDevice) {
        if (!Variant.isConnected(device)) {
            Log.i(TAG, "Paging ${device.address}")
            Variant.connect(device)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = intent.getParcelableExtra(
                BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
            )
            when (intent.action) {
                // A unit still pairing is left alone: dialling it, or cycling Bluetooth on it,
                // breaks the pairing.
                BluetoothDevice.ACTION_ACL_CONNECTED -> if (device != null && isTarget(device) &&
                    device.bondState == BluetoothDevice.BOND_BONDED
                ) {
                    setLinked(device)
                    onUnitLinked(device)
                }
                // Just paired, on a link that came up while pairing.
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (device != null &&
                    intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1) ==
                    BluetoothDevice.BOND_BONDED && isTarget(device)
                ) {
                    setLinked(device)
                    onUnitLinked(device)
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED ->
                    if (device != null && device == lastLinked) setLinked(null)
                BluetoothAdapter.ACTION_STATE_CHANGED ->
                    if (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1) ==
                        BluetoothAdapter.STATE_ON
                    ) {
                        Variant.makeDiscoverable(adapter)
                    }
                BluetoothDevice.ACTION_PAIRING_REQUEST ->
                    if (device != null && Variant.confirmPairing(device, intent) &&
                        isOrderedBroadcast
                    ) {
                        abortBroadcast()
                    }
                // Classic devices only: a head unit's iAP is over RFCOMM, and SDP on an LE-only
                // device runs GATT discovery instead.
                BluetoothDevice.ACTION_FOUND -> {
                    if (device == null || device.bondState != BluetoothDevice.BOND_NONE ||
                        (device.type != BluetoothDevice.DEVICE_TYPE_CLASSIC && device.type != BluetoothDevice.DEVICE_TYPE_DUAL)
                    ) {
                        return
                    }
                    // What the unit put in its inquiry response (EIR), which the stack keeps as the
                    // device's UUIDs: iAP there needs no SDP. Many units put nothing there.
                    val eir = device.uuids
                    val cls = intent.getParcelableExtra(BluetoothDevice.EXTRA_CLASS, BluetoothClass::class.java)
                    Log.i(
                        TAG,
                        "Found ${device.address} (${device.name}), class ${cls?.deviceClass?.let { "0x%04x".format(it) }}, " +
                            "EIR services ${eir?.contentToString() ?: "none"}",
                    )
                    when {
                        inProfile(device) || hostsIap(eir) -> pair(device)
                        cls?.deviceClass in CAR_CLASSES -> {
                            // Likely a head unit: asked now, the scan cut short for it, rather than
                            // after the scan with everything else.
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
                    if (device.address == probing?.address) {
                        handler.removeCallbacks(probeTimeout)
                        probing = null
                        probeUntil = 0
                    }
                    if (device.bondState == BluetoothDevice.BOND_NONE && hostsIap(uuids)) {
                        pair(device)
                    }
                    probeNext()
                }
            }
        }
    }
}
