package io.github.cfraz89.slipstream

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.IOException

/**
 * Waits for a head unit, pages it until it dials the iAP service, and runs one session at a
 * time. The platform build runs it from boot; the generic one from its activity.
 */
class SlipstreamService : Service() {
    companion object {
        private const val TAG = "slipstream"
        const val CHANNEL = "slipstream"
        const val NOTIFICATION_ID = 1
        /** Disconnect, from the notification or the remote: turns Slipstream off. */
        const val ACTION_STOP = "io.github.cfraz89.slipstream.STOP"
        /** Try again after giving up on a unit. */
        const val ACTION_RETRY = "io.github.cfraz89.slipstream.RETRY"
        const val WAITING = "Ready to connect"
        private const val BLOCKED_CHANNEL = "blocked"
        private const val BLOCKED_ID = 4

        /** How often to page an absent unit, and how long to wait before cycling a link that is up. */
        private const val OFFER_WAIT_MS = 20_000L
        private const val OFFER_WAIT_MAX_MS = 60_000L
        /** Once the head unit's link is up, how long it gets to dial iAP before we dial it. */
        private const val UNIT_DIAL_GRACE_MS = 8_000L
        /** How long a session on a channel we dialled is still setting up iAP2, and can give way. */
        private const val DIALLED_SETUP_MS = 6_000L
        private const val MAX_CYCLES = 2
        /** At most this many relinks after sessions in any window this long. */
        private const val MAX_RELINKS = 3
        private const val RELINK_WINDOW_MS = 30_000L
        private const val SCAN_QUIET_MS = 30_000L
        private const val SETUP_CHECK_MS = 5_000L

        fun createChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Connection", NotificationManager.IMPORTANCE_LOW),
            )
        }

        private fun name(device: BluetoothDevice): String = try {
            device.name ?: device.address
        } catch (e: SecurityException) {
            device.address
        }

        private fun now() = SystemClock.elapsedRealtime()
    }

    private val thread = HandlerThread("slipstream")
    private lateinit var notification: Notification.Builder
    private lateinit var handler: Handler
    private lateinit var bluetooth: Bluetooth
    private lateinit var wifi: AccessoryWifi
    private var session: Session? = null
    private var sessionDialled = false
    private var sessionStarted = 0L
    /** Where we can't page, a unit already linked at start gets only the dial grace. */
    private var offerWait = if (Variant.canPage()) OFFER_WAIT_MS else UNIT_DIAL_GRACE_MS
    private var waitingSince = 0L
    /** When the last scan for an unpaired head unit started, for [Bluetooth.scanWanted]; 0 when not scanning. */
    private var lastScan = 0L
    /**
     * No scan until then: a unit reconnecting after a session, a renewed link or a retry does it
     * through the gaps a scan leaves, and slowly.
     */
    private var scanQuietUntil = 0L

    private fun holdScanning() {
        scanQuietUntil = now() + SCAN_QUIET_MS
        bluetooth.stopDiscovery()
        lastScan = 0
    }
    /** Bluetooth cycles left before only dialling; refilled by a session. */
    private var cyclesLeft = MAX_CYCLES
    /** The head unit given up on, for Retry. */
    private var gaveUpOn: BluetoothDevice? = null
    /** When the relinks in the last [RELINK_WINDOW_MS] went, oldest first. */
    private val relinks = ArrayDeque<Long>()
    private var pendingRelink: Runnable? = null
    private lateinit var stopAction: Notification.Action
    private lateinit var retryAction: Notification.Action

    override fun onCreate() {
        super.onCreate()
        Variant.prepare(this)
        Profiles.migrate(this)
        createChannel(this)
        stopAction = action("Disconnect", ACTION_STOP, 0)
        retryAction = action("Retry", ACTION_RETRY, 1)
        notification = Notification.Builder(this, CHANNEL)
            .setContentTitle(applicationInfo.loadLabel(packageManager))
            .setContentText(WAITING)
            .setSmallIcon(Variant.NOTIFICATION_ICON)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(Variant.openApp(this))
            .setActions(stopAction)
        startForeground(NOTIFICATION_ID, notification.build(), Variant.foregroundServiceTypes())
        Variant.onStatus(this, WAITING, false)

        Native.init(File(filesDir, "homekit.bin").path, Variant.REPORTER)
        thread.start()
        handler = Handler(thread.looper)
        wifi = AccessoryWifi(this, handler)
        AccessoryWifi.reset()
        bluetooth = Bluetooth(this, handler) { socket -> handler.post { accept(socket) } }
        if (!Variant.canPage()) {
            // A unit dials iAP only on a fresh link, and may carry it on a channel we dial then
            // too: give it a moment to dial first.
            bluetooth.setOnUnitLinked { unit ->
                if (!Profiles.accepts(this, unit.address)) {
                    Log.i(TAG, "${name(unit)}'s profile is disabled; ignoring it")
                    return@setOnUnitLinked
                }
                // A fresh link: give it the full wait before renewing it.
                gaveUpOn = null
                waitingSince = now()
                offerWait = OFFER_WAIT_MS
                if (session == null) status("${name(unit)} connected")
                handler.postDelayed({
                    if (session == null && !blocked(unit)) {
                        status("Calling ${name(unit)}")
                        bluetooth.dial(unit)
                    }
                }, UNIT_DIAL_GRACE_MS)
            }
        }
        handler.post {
            bluetooth.start()
            waitingSince = now()
            handler.post(watch)
            handler.post(checkSetup)
        }
    }

    private fun action(title: String, intentAction: String, requestCode: Int): Notification.Action {
        val intent = PendingIntent.getService(
            this, requestCode, Intent(this, SlipstreamService::class.java).setAction(intentAction),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Action.Builder(null, title, intent).build()
    }

    /**
     * While streaming, the notification asks to be a Live Update: top of the shade, and a chip in
     * the status bar that opens the remote.
     */
    private fun promote(on: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        synchronized(notification) {
            notification.setRequestPromotedOngoing(on)
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, notification.build())
        }
    }

    /** Where things are up to, in the notification; [retryable] offers Retry where it has given up. */
    fun status(text: String, retryable: Boolean = false) {
        Log.i(TAG, "Status: $text")
        Variant.onStatus(this, text, retryable)
        synchronized(notification) {
            statusText = text
            statusRetryable = retryable
            show()
        }
    }

    private var statusText = WAITING
    private var statusRetryable = false
    /** What's left to set up, as the app's screens list it; shown in place of the status. */
    private var setupIssues = emptyList<String>()

    private fun show() = synchronized(notification) {
        val issues = if (session == null) setupIssues else emptyList()
        if (issues.isEmpty()) {
            notification.setContentText(statusText).setStyle(null)
        } else {
            val text = issues.singleOrNull() ?: "${issues.size} issues"
            notification.setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(issues.joinToString("\n")))
        }
        if (statusRetryable && issues.isEmpty()) {
            notification.setActions(retryAction, stopAction)
        } else {
            notification.setActions(stopAction)
        }
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification.build())
    }

    private val checkSetup = object : Runnable {
        override fun run() {
            handler.postDelayed(this, SETUP_CHECK_MS)
            val found = Variant.setupIssues(this@SlipstreamService)
            if (found != setupIssues) {
                setupIssues = found
                show()
            }
        }
    }

    /**
     * Whether [Variant.blocker] keeps [unit] from a session. If so, says so in a notification that
     * alerts: the connection one is silent.
     */
    private fun blocked(unit: BluetoothDevice): Boolean {
        val manager = getSystemService(NotificationManager::class.java)
        val blocker = Variant.blocker(this)
        if (blocker == null) {
            manager.cancel(BLOCKED_ID)
            return false
        }
        status("$blocker; can't connect to ${name(unit)}", true)
        manager.createNotificationChannel(
            NotificationChannel(BLOCKED_CHANNEL, "Can't connect", NotificationManager.IMPORTANCE_HIGH),
        )
        manager.notify(
            BLOCKED_ID,
            Notification.Builder(this, BLOCKED_CHANNEL)
                .setSmallIcon(Variant.NOTIFICATION_ICON)
                .setContentTitle("Can't connect to ${name(unit)}")
                .setContentText("$blocker. Start it, then retry.")
                .setOnlyAlertOnce(true)
                .setContentIntent(Variant.openApp(this))
                .setActions(retryAction)
                .build(),
        )
        gaveUpOn = unit
        return true
    }

    /** A fresh start with the head unit given up on: its link renewed. */
    private fun retry() {
        cyclesLeft = MAX_CYCLES
        val unit = gaveUpOn ?: bluetooth.headUnit()
        gaveUpOn = null
        if (session != null || unit == null) {
            status(if (session != null) "Already in a session" else WAITING)
            return
        }
        status("Trying ${name(unit)} again")
        waitingSince = now()
        pendingRelink?.let(handler::removeCallbacks)
        holdScanning()
        bluetooth.relink(unit)
    }

    /** Without a session: find the head unit, and page it until it dials in. */
    private val watch = object : Runnable {
        override fun run() {
            handler.postDelayed(this, 2000)
            if (session != null) return
            val unit = bluetooth.headUnit()
            if (!Variant.canPage()) {
                // Nothing to do until the head unit links: its link coming up is the cue. A unit given
                // up on is left alone until it relinks or the user retries.
                val linked = unit != null && bluetooth.isLinked(unit)
                if (linked && gaveUpOn == null) renewLink(unit!!)
                if (!linked && Bluetooth.scanWanted && now() >= scanQuietUntil) {
                    if (now() - lastScan >= Bluetooth.DISCOVERY_INTERVAL_MS) {
                        bluetooth.discover()
                        lastScan = now()
                    }
                } else if (lastScan != 0L) {
                    bluetooth.stopDiscovery()
                    lastScan = 0
                }
                return
            }
            if (unit == null) {
                if (now() - waitingSince >= Bluetooth.DISCOVERY_INTERVAL_MS) {
                    bluetooth.discover()
                    waitingSince = now()
                }
                return
            }
            // Android's stack brings its own profiles up on a page, which is the head unit's cue to dial
            // iAP; the link is only cycled if that turns out not to be enough.
            if (now() - waitingSince < offerWait) return
            waitingSince = now()
            if (!Variant.isConnected(unit)) {
                bluetooth.page(unit)
            } else if (Variant.setting(this@SlipstreamService, "relink", "false").toBoolean()) {
                Log.i(TAG, "No iAP channel offered in ${offerWait}ms; cycling the link")
                bluetooth.relink(unit)
                offerWait = minOf(offerWait * 2, OFFER_WAIT_MAX_MS)
            }
        }
    }

    /**
     * Where we can't page: a linked unit that hasn't dialled iAP gets a renewed link, a couple of
     * times at most so a unit that won't do CarPlay doesn't have Bluetooth cycling all day, and
     * after that is only dialled.
     */
    private fun renewLink(unit: BluetoothDevice) {
        if (now() - waitingSince < offerWait) return
        waitingSince = now()
        if (blocked(unit)) return
        holdScanning()
        if (cyclesLeft > 0) status("Renewing the link to ${name(unit)}")
        if (cyclesLeft > 0 && Variant.cycleBluetooth()) {
            cyclesLeft--
            status(WAITING)
        } else {
            status("Calling ${name(unit)}")
            bluetooth.dial(unit)
        }
        offerWait = minOf(offerWait * 2, OFFER_WAIT_MAX_MS)
    }

    private fun accept(socket: BluetoothSocket) {
        val dialled = bluetooth.wasDialled(socket)
        if (!Profiles.accepts(this, socket.remoteDevice.address)) {
            Log.i(TAG, "${socket.remoteDevice}'s profile is disabled; refusing it")
            Bluetooth.closeQuietly(socket)
            return
        }
        if (session == null && blocked(socket.remoteDevice)) {
            Bluetooth.closeQuietly(socket)
            return
        }
        session?.let { current ->
            // A unit carries iAP2 on the channel it opened over one we dialled, if it opens one.
            if (sessionDialled && !dialled && now() - sessionStarted < DIALLED_SETUP_MS) {
                Log.i(TAG, "The head unit dialled in; dropping the channel we dialled")
                session = null
                current.stop()
            } else {
                Log.w(TAG, "Already in a session; refusing ${socket.remoteDevice}")
                Bluetooth.closeQuietly(socket)
                return
            }
        }
        sessionDialled = dialled
        sessionStarted = now()
        offerWait = OFFER_WAIT_MS
        val unit = socket.remoteDevice
        holdScanning()
        status("Connecting to ${name(unit)}")
        Profiles.connecting(this, unit.address, name(unit))
        val started = Session(this, handler, socket, wifi, { status(it) }, ::promote) { ended ->
            if (session !== ended) return@Session
            session = null
            Profiles.disconnected(this)
            waitingSince = now()
            holdScanning()
            if (ended.streamed) cyclesLeft = MAX_CYCLES
            // The head unit only dials iAP on a fresh link, and stays connected after a session
            // ends; cycle it so the next one can start, however many have failed.
            relinkAfterSession(unit)
        }
        session = started
        try {
            started.start(bluetooth.name(), bluetooth.address(), codec())
        } catch (e: IOException) {
            Log.e(TAG, "Could not start a session", e)
            Bluetooth.closeQuietly(socket)
            session = null
            Profiles.disconnected(this)
        }
    }

    /** [Bluetooth.relink], held back so sessions that fail fast can't cycle the link nonstop. */
    private fun relinkAfterSession(unit: BluetoothDevice) {
        while (relinks.isNotEmpty() && now() - relinks.first() >= RELINK_WINDOW_MS) relinks.removeFirst()
        val delay = if (relinks.size < MAX_RELINKS) 0L else relinks.first() + RELINK_WINDOW_MS - now()
        if (delay > 0) status("Trying ${name(unit)} again in ${(delay + 999) / 1000} s")
        val relink = Runnable {
            pendingRelink = null
            if (session != null) return@Runnable
            relinks.addLast(now())
            bluetooth.relink(unit)
        }
        pendingRelink = relink
        handler.postDelayed(relink, delay)
    }

    private fun codec() = when (Variant.setting(this, "codec", "auto")) {
        "h264" -> Native.CODEC_H264
        "hevc" -> Native.CODEC_HEVC
        else -> Native.CODEC_AUTO
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                Variant.onStopRequested(this)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RETRY -> handler.post(::retry)
        }
        return Variant.onStartCommand(this, intent)
    }

    /** Re-declare the foreground service with more types, once their consent is in hand. */
    fun promote(foregroundServiceTypes: Int) {
        startForeground(NOTIFICATION_ID, notification.build(), foregroundServiceTypes)
    }

    override fun onDestroy() {
        handler.removeCallbacks(watch)
        handler.removeCallbacks(checkSetup)
        pendingRelink?.let(handler::removeCallbacks)
        handler.post {
            // Cleared first, so the session's end isn't taken for a dropped one and relinked.
            val stopping = session
            session = null
            if (stopping != null) Profiles.disconnected(this)
            stopping?.stop()
            bluetooth.stop()
            wifi.leave()
            // After leave(), so the variant's own teardown follows the WiFi being handed back.
            Variant.onServiceDestroyed(this)
            thread.quitSafely()
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
