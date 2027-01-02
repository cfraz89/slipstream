@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Handler
import android.bluetooth.BluetoothDevice
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import io.github.cfraz89.slipstream.aa.AndroidAuto
import io.github.cfraz89.slipstream.ui.R as UiR
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.Hud
import io.github.cfraz89.slipstream.launcher.LauncherTheme
import io.github.cfraz89.slipstream.launcher.PhoneDash
import io.github.cfraz89.slipstream.launcher.PhoneDashPanel
import io.github.cfraz89.slipstream.launcher.PhoneModePill
import io.github.cfraz89.slipstream.launcher.hudCaption
import io.github.cfraz89.slipstream.launcher.hudText
import io.github.cfraz89.slipstream.launcher.tappable
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

/**
 * The main screen: connection state and setup issues while waiting, a remote for the device
 * during a session. Keeps the screen on while showing.
 */
open class PhoneRemoteActivity : ComponentActivity(), ProfileEditor {
    override val editingProfile: String? get() = if (preview) intent.getStringExtra(Profiles.EXTRA_PROFILE) else null

    companion object {
        var connected by shared { mutableStateOf(false) }
        /** The last thing that went wrong, shown a while. */
        var failure by shared { mutableStateOf<Failure?>(null) }
            private set

        sealed class Failure {
            private val atUptimeMs = SystemClock.uptimeMillis()
            val freshFor get() = atUptimeMs + FAILURE_FRESH_MS - SystemClock.uptimeMillis()

            class Message(val text: Wording) : Failure()

            /** To the device at [address]; [reason] is null where it isn't known. */
            class Connection(val address: String, val reason: Wording?) : Failure()
        }

        fun failed(message: Wording) {
            failure = Failure.Message(message)
        }

        fun connectionFailed(address: String, reason: Wording? = null) {
            failure = Failure.Connection(address, reason)
        }

        /** A new attempt is under way. */
        fun clearConnectionFailure() {
            if (failure is Failure.Connection) failure = null
        }

        /** Shows the connection screen in place of the remote. */
        fun home() {
            current.get()?.let { it.runOnUiThread { it.shownRemote = false } }
        }

        private const val RECHECK_MS = 2_000L
        /** Longest the launch screen is held; the loading arc takes over after. */
        private const val SPLASH_MS = 1_000L

        private const val EXTRA_PREVIEW = "io.github.cfraz89.slipstream.remote.PREVIEW"

        private var current = WeakReference<PhoneRemoteActivity>(null)

        /** The app as it was left; must match the icon's intent. */
        fun openIntent(context: Context): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClass(context, PhoneRemoteActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

        /** Over the caller, so back returns to it: inert controls, or live ones during a session. */
        fun previewIntent(context: Context): Intent =
            Profiles.editing(context, Intent(context, PhoneRemotePreviewActivity::class.java).putExtra(EXTRA_PREVIEW, true))

        val open get() = current.get()?.isFinishing == false

        fun close() {
            current.get()?.let { it.runOnUiThread { if (it.shownRemote) it.finish() } }
        }
    }

    /** Keeps the remote up across a mode change, when the display briefly goes. */
    private var shownRemote by mutableStateOf(false)
    private val listeningPref by lazy { PrefState(Profiles.global(this)) { SlipstreamMode.isListening(this) } }
    private val listening get() = listeningPref.value
    private val devicesPref by lazy { PrefState(Profiles.global(this)) { Home.devices(this) } }
    /** Counts the switch's flips, each of which pulses from the logo. */
    private var toggles by mutableIntStateOf(0)
    private val snackbars = SnackbarHostState()
    private var setup by mutableStateOf<Loadable<List<SetupStep>>>(Loadable.Loading)
    private var help by mutableStateOf<Help?>(null)
    private var ask by mutableStateOf<Ask?>(null)

    private val main = Handler(Looper.getMainLooper())
    private val dim = RemoteDim(this) { connected && !preview }
    private val background = Executors.newSingleThreadExecutor()
    /** Checks are slow; one waits behind the running one and the rest are dropped, so results stay fresh. */
    private val checks =java.util.concurrent.ThreadPoolExecutor(
        1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, java.util.concurrent.ArrayBlockingQueue(1),
        java.util.concurrent.ThreadPoolExecutor.DiscardPolicy(),
    )

    private var rows by mutableStateOf(emptyList<List<RemoteControl>>())
    private var layout by mutableStateOf(RemoteLayout(emptyList()))
    private var navbar by mutableStateOf(emptyList<Navbar.Part>())
    private var switchgear by mutableStateOf<RemoteScene.SchemeControls?>(null)
    private var profile by mutableStateOf<Profile?>(null)
    private var deviceName by mutableStateOf<String?>(null)
    private var device by mutableStateOf<KnownDevice?>(null)
    /** Opened from settings outside a session. */
    private var preview = false

    private val tones by lazy { RemoteTones(this) }
    private val surface get() = tones.surface
    private val onSurface get() = tones.onSurface
    private val onSurfaceVariant get() = tones.onSurfaceVariant
    private val neutral get() = tones.neutral
    private val primaryContainer get() = tones.primaryContainer
    private val onPrimaryContainer get() = tones.onPrimaryContainer
    private val tertiary get() = tones.tertiary
    private val tertiaryContainer get() = tones.tertiaryContainer
    private val onTertiaryContainer get() = tones.onTertiaryContainer
    private val primary get() = tones.primary
    private val sheet get() = tones.sheet

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preview = intent.getBooleanExtra(EXTRA_PREVIEW, false) && !connected
        if (this !is PhoneRemotePreviewActivity) current = WeakReference(this)
        window.setDecorFitsSystemWindows(false)
        setContent {
            LaunchedEffect(connected) {
                keepAwake()
                dim.refresh()
            }
            Framed { PhoneRemote() }
        }
        if (!preview && !connected) holdSplash()
    }

    @Composable
    protected open fun Framed(remote: @Composable () -> Unit) = remote()

    /** The launch screen's icon sits where the logo does, so it stands in for loading until the first check. */
    private fun holdSplash() {
        val until = SystemClock.uptimeMillis() + SPLASH_MS
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val ready = setup !is Loadable.Loading || !listening || SystemClock.uptimeMillis() > until
                if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                return ready
            }
        })
    }

    override fun onStart() {
        super.onStart()
        if (!preview) Bluetooth.remoteShown(true)
        setupWatch.start()
        if (!preview) background.execute { Updates.available(this) }
    }

    /** Settings opened from here may have changed things. */
    override fun onResume() {
        super.onResume()
        SlipstreamMode.listen(this)
        dim.start()
        keepAwake()
        if (!preview) SetupActions.autoSetUp(this, ::checkSetup)
        // Back from Accessibility with the reader on, where it didn't carry pairing on itself.
        if (Pairing.beginWhenReading && PairingReader.on(this)) Pairing.begin(this)
        refreshProfile()
    }

    private fun refreshProfile() {
        deviceName = Profiles.activeDeviceName(this)
        device = Profiles.activeDeviceAddress()?.let { address ->
            Devices.all(this).firstOrNull { it.address.equals(address, ignoreCase = true) }
        }
        profile = Profiles.current(this)
        rows = RemoteControl.rows(this)
        layout = RemoteLayout.load(this)
        navbar = RemoteScene.navbar(this)
        switchgear = RemoteScene.switchgear(this)
    }

    override fun onPause() {
        dim.stop()
        super.onPause()
    }

    private val awake by lazy { RemoteAwake(window, main) }

    private fun keepAwake() = awake.refresh(connected && !preview)

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        dim.touched()
        keepAwake()
        return super.dispatchTouchEvent(event)
    }

    override fun onStop() {
        setupWatch.stop()
        if (!preview) {
            Bluetooth.remoteShown(false)
            // Devices are only searched for while this shows.
            NearbyDevices.removeAll(NearbyDevice.State.UNPAIRED)
        }
        super.onStop()
    }

    override fun onDestroy() {
        if (current.get() === this) current = WeakReference(null)
        awake.stop()
        background.shutdown()
        checks.shutdown()
        super.onDestroy()
    }

    private fun send(code: Int, down: Boolean) {
        if (preview) return
        background.execute { DeviceDisplay.remote(this, code, down) }
    }

    private fun sendSwitchgear(code: Int, down: Boolean) = Switchgear.copied(this, code, down)

    private fun press(code: Int) {
        send(code, true)
        send(code, false)
    }

    private fun pair(device: NearbyDevice) {
        val remote = getSystemService(android.bluetooth.BluetoothManager::class.java).adapter.getRemoteDevice(device.address)
        try {
            if (remote.createBond()) {
                NearbyDevices.put(device.copy(state = NearbyDevice.State.PAIRING))
                // Pairing from here is consent to connect.
                Devices.setEnabled(this, device.address, device.name, true)
            } else {
                NearbyDevices.remove(device.address)
            }
        } catch (e: SecurityException) {
            Log.w("slipstream", "Can't pair with ${device.address}: ${e.message}")
            NearbyDevices.remove(device.address)
        }
    }

    private fun connectDevice(address: String) {
        SlipstreamMode.tell(this, SlipstreamService.ACTION_CONNECT, address)
        NearbyDevices.remove(address, NearbyDevice.State.DISABLED)
    }

    private fun editDevice(address: String) =
        startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_DEVICE, address))

    private fun autoconnect(device: DeviceRow, on: Boolean) {
        Devices.all(this).firstOrNull { it.address == device.address }?.let { setAutoconnect(this, it, on) }
    }

    private var removing by mutableStateOf<String?>(null)

    private fun remove(device: DeviceRow) {
        removing = device.address
        lifecycleScope.launch {
            val removed = withContext(Dispatchers.IO) { removeDevice(this@PhoneRemoteActivity, device.address) }
            removing = null
            if (!removed) failed(cantUnpair(device.title))
        }
    }

    /** After a grant. */
    private fun recheck() {
        if (preview) return
        SetupActions.autoSetUp(this, ::checkSetup)
        checkSetup()
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        recheck()
    }

    private val setupWatch by lazy { SetupWatch(this, main, ::checkSetup) }

    private fun checkSetup() {
        // The server's grant can answer after onDestroy.
        if (checks.isShutdown) return
        checks.execute {
            val startedAt = SystemClock.uptimeMillis()
            val found = SetupActions.steps(this)
            // The first list isn't settled until an automatic start has had its say.
            val settled = !ServerStarter.starting
            // Permissions the server or the dialog has since granted.
            if (!preview && !SlipstreamService.running && Listening.current is Loadable.Loading && SlipstreamMode.ready(this)) {
                SlipstreamMode.listen(this)
            }
            Log.d("slipstream", "Setup: ${found.map { steps -> steps.map { it.issue } }} in ${SystemClock.uptimeMillis() - startedAt}ms")
            main.post {
                setup = if (!settled && setup is Loadable.Loading) Loadable.Loading else setup.updatedBy(found)
                val adapter = getSystemService(android.bluetooth.BluetoothManager::class.java).adapter
                fun bond(address: String) = adapter.getRemoteDevice(address).bondState
                NearbyDevices.settle({ bond(it) == BluetoothDevice.BOND_BONDED }, { bond(it) == BluetoothDevice.BOND_BONDING })
                val busy = found.getOrNull().orEmpty().any { it.busy }
                setupWatch.recheckIn(RECHECK_MS.takeIf { busy || SetupIssue.recheck(found.map { steps -> steps.map { it.issue } }) })
            }
        }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    private fun PhoneRemote() = LauncherTheme(dark = true) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            run {
                LaunchedEffect(connected) {
                    if (connected) shownRemote = true else PhoneDash.close()
                }
                // Taps must not take focus from the device, but back needs it.
                val unfocusable = connected && !preview && !PhoneDash.isOpen
                LaunchedEffect(unfocusable) {
                    if (unfocusable) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                    }
                }
                val fade = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
                SharedTransitionLayout {
                    AnimatedContent(
                        connected || preview || shownRemote,
                        transitionSpec = { fadeIn(fade) togetherWith fadeOut(fade) },
                        label = "screen",
                    ) { remote ->
                        val shared = Shared(this@SharedTransitionLayout, this)
                        if (remote) Controls(shared) else Connect(shared)
                    }
                }
                ask?.let { AskDialog(it) }
                help?.let { SlipstreamTheme { HelpScreen(it) { help = null } } }
                EncoderNotice()
            }
        }
    }

    @Composable
    private fun EncoderNotice() {
        val notices = remember { SnackbarHostState() }
        val fallback = connected && !preview && ScreenStream.softwareFallback
        LaunchedEffect(fallback) {
            if (!fallback) {
                notices.currentSnackbarData?.dismiss()
                return@LaunchedEffect
            }
            val result = notices.showSnackbar(
                getString(R.string.software_encoding),
                actionLabel = getString(R.string.report_issue),
                withDismissAction = true,
                duration = SnackbarDuration.Indefinite,
            )
            if (result == SnackbarResult.ActionPerformed) report(getString(R.string.encoding_failed))
        }
        Box(Modifier.fillMaxSize().screenPadding().padding(16.dp), contentAlignment = Alignment.TopCenter) {
            SnackbarHost(notices)
        }
    }

    private fun report(title: String) = startActivity(
        Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_REPORT, title),
    )

    @Composable
    private fun AskDialog(question: Ask) {
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(stringResource(question.title)) },
            text = { Text(question.text.text()) },
            confirmButton = {
                Button(onClick = {
                    ask = null
                    question.onYes()
                }) { Text(stringResource(question.yes)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    ask = null
                    question.onNo()
                }) { Text(stringResource(question.no)) }
            },
        )
    }

    @Composable
    private fun Controls(shared: Shared) {
        val scene = RemoteScene(
            this, tones, rows, layout, navbar, switchgear,
            press = if (preview) null else ::send, pressSwitchgear = if (preview) null else ::sendSwitchgear,
        )
        RemoteControls(scene, Modifier.fillMaxSize().background(surface).screenPadding()) {
            Header(shared, it)
        }
        if (!preview) {
            PhoneDashPanel(Modifier.screenPadding())
            PhoneModePill(Modifier.screenPadding())
        }
    }

    @Composable
    private fun Header(shared: Shared, modifier: Modifier) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        RemoteHeader(
            tones, deviceName ?: stringResource(R.string.connected), Modifier.fillMaxWidth(),
            logo = Modifier.shared(shared, LOGO),
            titled = Modifier.shared(shared, STATUS),
            onEditProfile = profile?.id?.takeUnless { preview }?.let { id ->
                { startActivity(Intent(this@PhoneRemoteActivity, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PROFILE, id)) }
            },
            device = device?.shownIcon ?: DeviceIcon.SCREEN,
            onDevice = device?.address?.takeUnless { preview }?.let { address -> { editDevice(address) } },
            onDisconnect = {
                if (preview) {
                    finish()
                } else {
                    ask = Ask(
                        R.string.disconnect_ask, wording(R.string.disconnect_detail, deviceName ?: wording(R.string.the_device)),
                        R.string.disconnect, ::disconnect, R.string.cancel, {},
                    )
                }
            },
        )
        val aaProblem = when {
            preview -> null
            AndroidAuto.stuck -> R.string.aa_was_stuck
            AndroidAuto.missing -> R.string.aa_server_missing
            else -> null
        }
        if (aaProblem != null) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Notice(
                    stringResource(aaProblem), stringResource(R.string.open),
                    icon = UiR.drawable.ic_sl_warning,
                ) {
                    SetupActions.open(this@PhoneRemoteActivity, AndroidAuto.settings().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        // The pad changes with the mode and the schemes.
        LaunchedEffect(connected, HomeDash.pad) { refreshProfile() }
    }

    @Composable
    private fun Title(shared: Shared) {
        // Yellowtail, Apache 2.0.
        Text(
            "Slipstream",
            style = TextStyle(
                fontFamily = FontFamily(Font(R.font.yellowtail)),
                fontSize = 32.sp,
                brush = Brush.horizontalGradient(listOf(tertiary, primary)),
            ),
            maxLines = 1,
            modifier = Modifier.shared(shared, TITLE),
        )
    }

    @Composable
    private fun Connect(shared: Shared) {
        val home = Home.state(
            this, SessionStatus.current.text, SessionStatus.current.fault, Bluetooth.turn.paused,
            setup.map { steps -> SetupIssue.blocking(steps.map { it.issue }) }, Listening.current, devicesPref.value, listening,
            NearbyDevices.pairing(NearbyDevices.all)?.let { Devices.title(this, it.address, it.name) },
            NearbyDevices.disconnected(NearbyDevices.all)?.let { Devices.title(this, it.address, it.name) },
        )
        val connecting = SessionStatus.current.address ?: NearbyDevices.pairing(NearbyDevices.all)?.address
        val device = HomeView.deviceIcon(home.mode, connecting, ::devices)
        Column(Modifier.fillMaxSize().background(surface).screenPadding()) {
            HudAppBar(
                tones,
                Modifier.fillMaxWidth(),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // The script sits low in its line, so it's raised to look centred.
                        Box(Modifier.offset(y = (-4).dp)) { Title(shared) }
                        Spacer(Modifier.width(16.dp))
                        EnabledSwitch()
                    }
                },
            ) {
                HeaderButton(tones, UiR.drawable.ic_sl_settings, stringResource(R.string.settings), ::openSettings)
            }
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().padding(start = SCREEN_PADDING, end = SCREEN_PADDING, bottom = SCREEN_PADDING),
                contentAlignment = Alignment.Center,
            ) {
                if (maxWidth > maxHeight) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.weight(1f).fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Pulse(home.mode, device, shared, Modifier.weight(1f).fillMaxWidth())
                        }
                        Spacer(Modifier.width(24.dp))
                        Column(
                            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Waiting(home, shared)
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Pulse(home.mode, device, shared, Modifier.fillMaxWidth().height(PULSE))
                        Spacer(Modifier.height(24.dp))
                        Waiting(home, shared)
                    }
                }
            }
            val version = remember { Updates.label(this@PhoneRemoteActivity) }
            Row(
                Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp).heightIn(min = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    version, Modifier.weight(1f, fill = false), textAlign = TextAlign.Center,
                    style = hudText(14.sp, FontWeight.Normal, onSurfaceVariant),
                )
                val update = remember(Updates.checks) { if (preview) null else Updates.available(this@PhoneRemoteActivity).getOrNull() }
                update?.takeIf { setup !is Loadable.Loading }?.let { release -> UpdateButton(release) }
            }
        }
        LaunchedEffect(failure) {
            val shown = failure?.takeIf { it.freshFor > 0 } ?: return@LaunchedEffect
            when (shown) {
                is Failure.Connection -> {
                    delay(shown.freshFor)
                    failure = null
                }
                is Failure.Message -> {
                    snackbars.currentSnackbarData?.dismiss()
                    snackbars.showSnackbar(FailureVisuals(shown.text.text(this@PhoneRemoteActivity)))
                }
            }
        }
        LaunchedEffect(Sightings.all) {
            delay(Sightings.staleIn(Sightings.all, SystemClock.elapsedRealtime()) ?: return@LaunchedEffect)
            Sightings.expire(SystemClock.elapsedRealtime())
        }
        Box(Modifier.fillMaxSize().screenPadding().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
            SnackbarHost(snackbars) { data ->
                if (data.visuals is FailureVisuals) {
                    val colors = MaterialTheme.colorScheme
                    Snackbar(
                        data, containerColor = colors.errorContainer, contentColor = colors.onErrorContainer,
                        dismissActionContentColor = colors.onErrorContainer,
                    )
                    return@SnackbarHost
                }
                // The switch's snackbar takes the state's colour, as the pulse does.
                val content = if (listening) onPrimaryContainer else onTertiaryContainer
                Snackbar(
                    containerColor = if (listening) primaryContainer else tertiaryContainer,
                    contentColor = content,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // On, it's inverted in a disc, as the switch's thumb is.
                        Box(
                            Modifier.size(28.dp).clip(CircleShape).background(if (listening) content else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(UiR.drawable.ic_sl_power), null,
                                tint = if (listening) primaryContainer else content.copy(alpha = 0.4f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(data.visuals.message)
                    }
                }
            }
        }
    }

    @Composable
    private fun Waiting(home: HomeState, shared: Shared) {
        val view = HomeView.of(
            home,
            setUp = setup.getOrNull().orEmpty().none { it.issue.blocks },
            connecting = SessionStatus.current.address,
            failure = (failure as? Failure.Connection)?.takeIf { it.freshFor > 0 }?.let { HomeView.ConnectionFailure(it.address, it.reason) },
            devices = ::devices,
        )
        val swap = swap()
        AnimatedContent(
            view.top, Modifier.shared(shared, STATUS), transitionSpec = { swap }, contentAlignment = Alignment.Center,
            label = "status", contentKey = { it::class },
        ) { top ->
            when (top) {
                is HomeView.Top.Headline -> Headline(top)
                is HomeView.Top.Failed -> ErrorCard(
                    top.title.text(), top.reason?.text(),
                    onReport = { report(top.title.text(this@PhoneRemoteActivity)) },
                    onRetry = {
                        when (val retry = top.retry) {
                            HomeView.Retry.Service -> SlipstreamMode.retry(this@PhoneRemoteActivity)
                            is HomeView.Retry.Device -> act(retry.row, retry.action)
                        }
                    },
                    onDismiss = when (top.fault) {
                        Fault.ONE_OFF -> {
                            {
                                when (top.retry) {
                                    HomeView.Retry.Service -> SlipstreamMode.dismiss(this@PhoneRemoteActivity)
                                    is HomeView.Retry.Device -> clearConnectionFailure()
                                }
                            }
                        }
                        Fault.LASTING -> null
                    },
                    font = Hud,
                )
            }
        }
        AnimatedContent(
            view.body, transitionSpec = { swap }, contentAlignment = Alignment.TopCenter,
            label = "body", contentKey = { it::class },
        ) { body ->
            when (body) {
                HomeView.Body.Empty -> Spacer(Modifier.fillMaxWidth())
                is HomeView.Body.Connecting -> Connecting(body.address)
                is HomeView.Body.Devices -> Box(Modifier.fillMaxWidth().padding(top = 16.dp), contentAlignment = Alignment.TopCenter) {
                    DeviceRows(tones, body.rows, DeviceEdits(::autoconnect, { editDevice(it.address) }, ::remove), ::act)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
            Actions(home)
        }
    }

    @Composable
    private fun Connecting(address: String?) {
        Column(
            Modifier.fillMaxWidth().padding(top = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Loader(size = 72.dp, color = primary)
            if (address != null) {
                Pill(stringResource(UiR.string.cancel)) {
                    SlipstreamMode.tell(this@PhoneRemoteActivity, SlipstreamService.ACTION_CANCEL, address)
                }
            }
        }
    }

    private fun devices(): List<DeviceRow> = DeviceRow.of(
        devicesPref.value,
        NearbyDevices.all,
        Bluetooth.links + Sightings.fresh(Sightings.all, SystemClock.elapsedRealtime()).keys,
        removing,
    )

    private fun act(device: DeviceRow, action: DeviceAction) = when (action) {
        DeviceAction.PAIR -> NearbyDevices.all.firstOrNull { it.address.equals(device.address, ignoreCase = true) }?.let(::pair) ?: Unit
        DeviceAction.CONNECT, DeviceAction.RECONNECT -> connectDevice(device.address)
    }

    @Composable
    private fun Headline(headline: HomeView.Top.Headline) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(headline.text.text(), transitionSpec = { labelFade() }, label = "headline") { text ->
                Text(
                    text, Modifier.fillMaxWidth(),
                    style = hudText(if (text.length > 40) 18.sp else 24.sp, FontWeight.SemiBold, onSurface),
                    textAlign = TextAlign.Center,
                )
            }
            AnimatedContent(headline.hint?.text(), transitionSpec = { labelFade() }, label = "hint") { shown ->
                if (shown == null) {
                    Spacer(Modifier.fillMaxWidth())
                } else {
                    Text(
                        shown, Modifier.fillMaxWidth().padding(top = 16.dp),
                        style = hudCaption().copy(color = onSurfaceVariant), textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    /** The button and cards below the devices. */
    @Composable
    private fun Actions(home: HomeState) {
        // Retry is on the error card.
        if (home.action == HomeAction.USE_SLIPSTREAM) {
            Pill(stringResource(HomeAction.USE_SLIPSTREAM.label), icon = HomeAction.USE_SLIPSTREAM.icon) {
                startService(Intent(this@PhoneRemoteActivity, SlipstreamService::class.java).setAction(SlipstreamService.ACTION_USE_SLIPSTREAM))
            }
        }
        val (issues, warnings) = setup.getOrNull().orEmpty().partition { it.issue.blocks }
        val server = issues.find { it.issue == SetupIssue.SERVER_STOPPED }
        if (issues.isNotEmpty()) {
            val swap = swap()
            AnimatedContent(
                server?.let { step -> ServerStarter.manualError?.let { step to it } } to issues, transitionSpec = { swap },
                label = "issues", contentKey = { (failed, _) -> failed != null },
            ) { (failed, shown) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    failed?.let { (step, error) ->
                        ErrorCard(
                            error.title.text(), error.reason.text(),
                            onReport = { report(error.title.text(this@PhoneRemoteActivity)) },
                            onRetry = step.onClick,
                            onDismiss = ServerStarter::dismissManualError,
                            font = Hud,
                        )
                    }
                    Steps(shown - setOfNotNull(failed?.first))
                }
            }
        }
        Steps(warnings, warning = true)
    }

    @Composable
    private fun Steps(steps: List<SetupStep>, warning: Boolean = false) {
        if (steps.isNotEmpty()) {
            Column(
                Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(sheet)
                    .padding(16.dp),
            ) {
                for (step in steps) {
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            if (warning) {
                                Icon(
                                    painterResource(UiR.drawable.ic_sl_warning), stringResource(R.string.warning),
                                    Modifier.size(22.dp), tint = tertiary,
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            Text(
                                stringResource(step.issue.text),
                                style = hudText(15.sp, FontWeight.Normal, onSurface),
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Box(
                                Modifier.size(44.dp).tappable(CircleShape) { help = step.help },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_sl_info), stringResource(R.string.how_to),
                                    Modifier.size(22.dp), tint = tertiary,
                                )
                            }
                        }
                        val starting = step.issue == SetupIssue.SERVER_STOPPED && ServerStarter.starting
                        Pill(stringResource(step.action), busy = step.busy || starting) {
                            step.ask?.let { ask = it } ?: run {
                                step.onClick()
                                checkSetup()
                            }
                        }
                    }
                }
            }
        }
    }

    /** Beside the version; a ring while it installs. */
    @Composable
    private fun UpdateButton(release: Updates.Release) {
        val colors = MaterialTheme.colorScheme
        val install = Updates.install
        if (install != Updates.Install.Idle) {
            val ring = Modifier.padding(start = 12.dp).size(24.dp)
            val stroke = Stroke(with(LocalDensity.current) { 2.5.dp.toPx() }, cap = StrokeCap.Round)
            // The default waves are for a ring twice the size.
            val wave = 8.dp
            (install as? Updates.Install.Downloading)?.progress?.let {
                CircularWavyProgressIndicator(
                    progress = { it }, modifier = ring, color = colors.primary, stroke = stroke, trackStroke = stroke, wavelength = wave,
                )
            } ?: CircularWavyProgressIndicator(ring, color = colors.primary, stroke = stroke, trackStroke = stroke, wavelength = wave)
            return
        }
        TextButton(
            onClick = { Updates.install(this, release) },
            Modifier.padding(start = 4.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_sl_update), null, Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                release.build?.let { stringResource(R.string.update_to, it) } ?: stringResource(R.string.update),
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }

    /** With [action], [onTap] is its button's; else the whole notice's. */
    @Composable
    private fun Notice(
        text: String,
        action: String? = null,
        icon: Int = UiR.drawable.ic_sl_bluetooth,
        onTap: (() -> Unit)? = null,
    ) {
        Row(
            Modifier.widthIn(max = 420.dp).fillMaxWidth()
                .then(if (onTap != null && action == null) Modifier.tappable(RoundedCornerShape(20.dp), onClick = onTap) else Modifier)
                .clip(RoundedCornerShape(20.dp))
                .background(primaryContainer)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(icon), null, tint = onPrimaryContainer, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, style = hudText(16.sp, FontWeight.Medium, onPrimaryContainer), modifier = Modifier.weight(1f))
            if (action != null && onTap != null) {
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.height(44.dp).tappable(CircleShape, onClick = onTap).background(onPrimaryContainer)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(action.uppercase(), style = hudText(14.sp, FontWeight.SemiBold, primaryContainer).copy(shadow = null), maxLines = 1)
                }
            }
        }
    }

    @Composable
    private fun EnabledSwitch() {
        val label = stringResource(R.string.enabled)
        Switch(
            checked = listening,
            onCheckedChange = ::enable,
            modifier = Modifier.semantics { contentDescription = label },
            thumbContent = if (listening) {
                { Icon(painterResource(UiR.drawable.ic_sl_check), null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
            } else {
                null
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = onPrimaryContainer,
                checkedTrackColor = primaryContainer,
                checkedIconColor = primaryContainer,
                uncheckedThumbColor = onSurfaceVariant,
                uncheckedTrackColor = neutral,
                uncheckedBorderColor = onSurfaceVariant,
            ),
        )
    }

    private fun enable(on: Boolean) {
        SlipstreamMode.setListening(this, on)
        if (on) {
            SlipstreamMode.listen(this)
        } else {
            shownRemote = false
            stopService(Intent(this, SlipstreamService::class.java))
        }
        toggles++
        lifecycleScope.launch {
            snackbars.currentSnackbarData?.dismiss()
            snackbars.showSnackbar(getString(if (on) R.string.slipstream_enabled else R.string.slipstream_disabled))
        }
    }

    @Composable
    private fun Pill(
        label: String,
        modifier: Modifier = Modifier,
        busy: Boolean = false,
        icon: Int? = null,
        onTap: () -> Unit,
    ) {
        val size = modifier.height(52.dp).widthIn(min = 140.dp)
        if (busy) {
            // In the button's place, the same size so nothing around it moves.
            Box(size, contentAlignment = Alignment.Center) {
                LoadingIndicator(Modifier.size(48.dp), color = primary)
            }
            return
        }
        Box(
            size
                .tappable(CircleShape, onClick = onTap)
                .background(primaryContainer)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(painterResource(icon), null, tint = onPrimaryContainer, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(label.uppercase(), style = hudText(17.sp, FontWeight.SemiBold, onPrimaryContainer).copy(shadow = null))
            }
        }
    }

    /** Slow while listening, quick while connecting. */
    @Composable
    private fun Pulse(mode: HomeMode, device: DeviceIcon?, shared: Shared, modifier: Modifier) {
        val speed by animateFloatAsState(
            when (mode) {
                HomeMode.WAITING -> 1f
                HomeMode.CONNECTING -> 3f
                else -> 0f
            },
            tween(PULSE_EASE_MS),
            label = "speed",
        )
        val strength by animateFloatAsState(
            when (mode) {
                HomeMode.WAITING -> LISTENING_STRENGTH
                HomeMode.CONNECTING -> 1f
                else -> 0f
            },
            tween(PULSE_EASE_MS),
            label = "strength",
        )
        var phase by remember { mutableFloatStateOf(0f) }
        val moving = speed > 0f && strength > 0f
        LaunchedEffect(moving) {
            if (!moving) return@LaunchedEffect
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (last != 0L) phase = (phase + (now - last) / 1e9f * speed / WAVE_PERIOD_S) % 1f
                    last = now
                }
            }
        }
        // Behind the logo until the first state is read.
        val loading by animateFloatAsState(if (mode == HomeMode.LOADING) 1f else 0f, tween(PULSE_EASE_MS), label = "loading")
        val burst = remember { Animatable(1f) }
        var enabling by remember { mutableStateOf(true) }
        LaunchedEffect(toggles) {
            if (toggles == 0) return@LaunchedEffect
            enabling = listening
            burst.snapTo(0f)
            burst.animateTo(1f, tween(BURST_MS, easing = LinearOutSlowInEasing))
        }
        Box(modifier, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                // Switching off, the waves shrink into the logo in the off colour; switching on, they grow back out.
                val b = burst.value
                val away = if (b >= 1f) 0f else if (enabling) 1f - b else b
                val level = if (b >= 1f) strength else (1f - away) * LISTENING_STRENGTH
                if (level > 0f) {
                    val amplitude = AMPLITUDE.toPx()
                    val color = lerp(Color.White, tertiary, away)
                    val fade = Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), center, size.maxDimension / 2)
                    val wavelength = WAVELENGTH.toPx()
                    val shift = phase * wavelength
                    scale(1f - away, center) {
                        for (wave in WAVES) {
                            val y = center.y + wave.offset.toPx()
                            val path = Path()
                            var x = 0f
                            while (x <= size.width) {
                                val point = y - amplitude * sin(2 * PI.toFloat() * (x - shift) / wavelength)
                                if (x == 0f) path.moveTo(x, point) else path.lineTo(x, point)
                                x += 2f
                            }
                            drawPath(
                                path, fade, alpha = wave.alpha * level,
                                style = Stroke(wave.width.toPx(), cap = StrokeCap.Round),
                            )
                        }
                    }
                }
            }
            // While loading, the indicator stands in for the logo's disc.
            if (loading > 0f) {
                LoadingIndicator(
                    Modifier.size(LOADING_SIZE).alpha(loading), color = colorResource(R.color.sl_icon_background),
                )
                Image(painterResource(R.drawable.ic_sl_app_core), null, Modifier.size(PULSE_LOGO).alpha(loading))
            }
            val active by animateFloatAsState(
                if (mode == HomeMode.OFF || mode == HomeMode.PAUSED) 0f else 1f, tween(PULSE_EASE_MS), label = "active",
            )
            val paused by animateFloatAsState(if (mode == HomeMode.PAUSED) 1f else 0f, tween(PULSE_EASE_MS), label = "paused")
            val halo = colorResource(UiR.color.sl_icon_wave)
            Box(
                Modifier.shared(shared, LOGO).size(PULSE_LOGO).drawBehind { drawHalo(halo, (1f - loading) * active) },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painterResource(UiR.drawable.ic_sl_app), null,
                    Modifier.fillMaxSize().alpha((1f - loading) * (0.5f + 0.5f * active) * (1f - 0.6f * paused)),
                    colorFilter = if (active < 1f) ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(active) }) else null,
                )
                val swap = swap()
                AnimatedContent(device, transitionSpec = { swap }, contentAlignment = Alignment.Center, label = "device") { icon ->
                    Box(Modifier.size(PULSE_LOGO), contentAlignment = Alignment.Center) {
                        if (icon != null) DeviceDisc(tones, icon, Modifier.fillMaxSize())
                    }
                }
            }
            if (paused > 0f) {
                Icon(
                    painterResource(UiR.drawable.ic_sl_pause), null, tint = onSurface,
                    modifier = Modifier.size(PAUSE_GLYPH).alpha(0.55f * paused).scale(0.6f + 0.4f * paused),
                )
            }
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun disconnect() {
        if (preview) {
            finish()
            return
        }
        shownRemote = false
        startService(Intent(this, SlipstreamService::class.java).setAction(SlipstreamService.ACTION_DISCONNECT))
    }

}

internal class RemoteAwake(private val window: Window, private val main: Handler) {
    private val allowSleep = Runnable { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

    fun refresh(live: Boolean) {
        main.removeCallbacks(allowSleep)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!live) main.postDelayed(allowSleep, 120_000L)
    }

    fun stop() = main.removeCallbacks(allowSleep)
}

/** Separate so a preview opens fresh over settings. */
class PhoneRemotePreviewActivity : PhoneRemoteActivity() {
    private var zoom: PreviewZoom? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        zoom = PreviewZoom.take(this, recreated = savedInstanceState != null)
        super.onCreate(savedInstanceState)
    }

    @Composable
    override fun Framed(remote: @Composable () -> Unit) {
        val zoom = zoom ?: return remote()
        zoom.Animate()
        Box(zoom.element.fillMaxSize()) {
            remote()
            // Gone early: its header sits higher, without the status bar's inset.
            zoom.image?.let { image ->
                Image(
                    image, null, Modifier.fillMaxSize().graphicsLayer { alpha = (1f - 5f * zoom.fraction).coerceAtLeast(0f) },
                    contentScale = ContentScale.FillBounds,
                )
            }
        }
    }

    override fun finish() {
        if (zoom?.closing() != true) super.finish()
    }
}

/** Ignores the keyboard, which may still be up for the app before. */
@Composable
private fun Modifier.screenPadding() = windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))

private val PULSE = 200.dp
private val PULSE_LOGO = 96.dp
private val PAUSE_GLYPH = 56.dp
private val HALO_RING = 1.5.dp
private const val HALO_RING_ALPHA = 0.7f
/** Of the disc's radius. */
private const val HALO_REACH = 1.45f
private const val HALO_ALPHA = 0.22f

/** A ring and a glow, to lift the logo's disc off the background. */
private fun DrawScope.drawHalo(color: Color, alpha: Float) {
    if (alpha <= 0f) return
    val disc = size.minDimension * LOGO_DISC / 2
    val reach = disc * HALO_REACH
    val glow = Brush.radialGradient(
        1 / HALO_REACH to color.copy(alpha = HALO_ALPHA), 1f to color.copy(alpha = 0f), center = center, radius = reach,
    )
    drawCircle(glow, reach, alpha = alpha)
    drawCircle(color, disc, alpha = HALO_RING_ALPHA * alpha, style = Stroke(HALO_RING.toPx() * 2))
}
/** So the narrowest of its shapes still clears the logo's ring. */
private val LOADING_SIZE = 150.dp
/** At the listening pace. */
private const val WAVE_PERIOD_S = 3.6f

/** Weighted as ic_sl_app's streaks are. */
private class Wave(val offset: Dp, val width: Dp, val alpha: Float)

private val WAVELENGTH = 180.dp
private val AMPLITUDE = 16.dp
private val WAVES = listOf(Wave((-56).dp, 2.5.dp, 0.6f), Wave(0.dp, 3.dp, 0.8f), Wave(56.dp, 2.5.dp, 1f))
private const val PULSE_EASE_MS = 800
private const val BURST_MS = 900
private const val LISTENING_STRENGTH = 0.5f
private const val LABEL_FADE_MS = 250
/** Older failures aren't shown on opening home. */
private const val FAILURE_FRESH_MS = 60_000L

private class FailureVisuals(override val message: String) : SnackbarVisuals {
    override val actionLabel: String? = null
    override val withDismissAction = true
    override val duration = SnackbarDuration.Long
}

/** The old label out, then the new one in. */
private fun labelFade() = fadeIn(tween(LABEL_FADE_MS, delayMillis = LABEL_FADE_MS)) togetherWith fadeOut(tween(LABEL_FADE_MS))

@Composable
private fun swap(): ContentTransform {
    val motion = MaterialTheme.motionScheme
    val fade = motion.defaultEffectsSpec<Float>()
    val scale = motion.defaultSpatialSpec<Float>()
    val size = motion.defaultSpatialSpec<IntSize>()
    return ContentTransform(
        fadeIn(fade) + scaleIn(scale, SWAP_SCALE),
        fadeOut(fade) + scaleOut(scale, SWAP_SCALE),
        sizeTransform = SizeTransform(clip = false) { _, _ -> size },
    )
}

private const val SWAP_SCALE = 0.85f

/** Shared element keys. */
private const val LOGO = "logo"
private const val TITLE = "title"
private const val STATUS = "status"


@OptIn(ExperimentalSharedTransitionApi::class)
private class Shared(val scope: SharedTransitionScope, val visibility: AnimatedVisibilityScope)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Modifier.shared(shared: Shared, key: String): Modifier = with(shared.scope) {
    this@shared.sharedBounds(rememberSharedContentState(key), shared.visibility)
}
