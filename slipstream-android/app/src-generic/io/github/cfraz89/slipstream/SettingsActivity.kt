package io.github.cfraz89.slipstream

import android.Manifest
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.github.cfraz89.slipstream.aa.AndroidAuto
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import rikka.shizuku.Shizuku

/**
 * The app's screen: the mode, what's left to set up, and the choices; the phone remote instead during
 * a session. Opening it restarts the listening.
 */
class SettingsActivity : ComponentActivity(), ProfileEditor {

    /** The profile open, whose settings the screen shows and changes; null for the list of them. */
    private var editing by mutableStateOf<String?>(null)
    override val editingProfile: String? get() = editing

    companion object {
        private const val STATE_EDITING = "editing"
        private const val REQUEST_PERMISSIONS = 1
        private const val REQUEST_SHIZUKU = 4
        private const val DISCOVERABLE_SECONDS = 300
        const val SHIZUKU_PACKAGE = SetupIssue.SHIZUKU_PACKAGE

        val PERMISSIONS = arrayOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.NEARBY_WIFI_DEVICES,
            Manifest.permission.POST_NOTIFICATIONS,
            // The phone's wallpaper, for the launcher on the head unit.
            Manifest.permission.READ_MEDIA_IMAGES,
        )

        /**
         * Granted with the rest through Shizuku, but nothing waits on them: the weather, and the
         * system bar's mobile data network type.
         */
        private val OPTIONAL_PERMISSIONS = arrayOf(
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.READ_PHONE_STATE,
        )
    }

    private enum class Dialog { LOGS }

    /** A thing still to set up, with the button that sees to it and how to do it by hand. */
    private data class Step(
        val text: String,
        val action: String,
        val help: Help,
        val onClick: () -> Unit,
    )

    private var help by mutableStateOf<Help?>(null)

    /** Bumped by [refresh]: the screen reads everything afresh from settings and the system. */
    private var revision by mutableIntStateOf(0)
    private var dialog by mutableStateOf<Dialog?>(null)
    private var settingUp = false
    private var optionalTried = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        editing = savedInstanceState?.getString(STATE_EDITING)
        window.setDecorFitsSystemWindows(false)
        Shizuku.addRequestPermissionResultListener(shizukuResult)
        Profiles.global(this).registerOnSharedPreferenceChangeListener(prefsChanged)
        setContent {
            SlipstreamTheme {
                Screen()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_EDITING, editing)
    }

    private val shizukuResult =
        Shizuku.OnRequestPermissionResultListener { _, _ -> runOnUiThread(::refresh) }

    /** Whether a unit's link is up, for the Bluetooth shortcut. */
    private val prefsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        // And the session's profile, which a connecting head unit or the phone remote changes.
        if (key == "linked" || key == Profiles.KEY_ACTIVE || key == "listening") {
            runOnUiThread { revision++ }
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuResult)
        Profiles.global(this).unregisterOnSharedPreferenceChangeListener(prefsChanged)
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        SlipstreamMode.listen(this)
        Thread { Variant.rememberBluetoothAddress(this) }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refresh()
    }

    private fun refresh() {
        Profiles.migrate(this)
        revision++
        autoSetUp()
    }

    @Composable
    private fun Screen() {
        val open = editing?.takeIf { id -> Profiles.all(this).any { it.id == id } }
        // Out here, so coming back from a profile keeps the list where it was.
        val listScroll = rememberScrollState()
        AnimatedContent(
            open,
            transitionSpec = {
                // A profile slides in over the list, and back out the way it came.
                val forward = targetState != null
                (slideInHorizontally { if (forward) it else -it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { if (forward) -it / 4 else it } + fadeOut())
            },
            label = "profile",
        ) { shown ->
            if (shown == null) ProfileList(listScroll) else ProfileScreen(shown)
        }
        when (dialog) {
            Dialog.LOGS -> SendLogsDialog()
            null -> {}
        }
        help?.let { HelpScreen(it) { help = null } }
    }

    /** What's left to set up, and the profiles to pick one from. */
    @Composable
    private fun ProfileList(scroll: ScrollState) {
        key(revision) { Page(scroll) {
            TopBar("Profiles", ::finish)
            val steps = setupSteps()
            // Pairing has a card of its own, once there's Bluetooth to pair with.
            val unpaired = permissionsGranted() && bluetoothOn() && pairedDevices(this@SettingsActivity).isEmpty()
            if (steps.isNotEmpty()) {
                SetupCard(steps)
            }
            if (unpaired) {
                Spacer(Modifier.height(12.dp))
                PairCard()
            }
            ProfilesSection(this@SettingsActivity) { editing = it }
            Heading("Help")
            HelpCard()
        } }
    }

    /** Profile [id]'s settings; a change to the session's profile takes effect mid-session. */
    @Composable
    private fun ProfileScreen(id: String) {
        BackHandler { editing = null }
        val scroll = rememberScrollState()
        fun read() = Profiles.all(this).firstOrNull { it.id == id }
        // Outside the key, so typing the name doesn't rebuild the screen under the text field.
        var title by remember(id) { mutableStateOf(read()?.name.orEmpty()) }
        // Likewise, so the dimming carries on through the rebuild that toggling brings.
        val enabled = revision.let { Profiles.enabled(this, id) }
        val dim by animateFloatAsState(if (enabled) 1f else 0.38f, label = "dim")
        // Read afresh with each rebuild: an icon or name just saved shows, and isn't saved over.
        key(revision, id) { read()?.let { profile -> Page(scroll) {
            val isDefault = Profiles.default(this@SettingsActivity).id == profile.id
            TopBar(if (isDefault) profile.name else title.ifBlank { profile.name }) { editing = null }
            EnabledSwitch(profile.id, isDefault)
            Column(Modifier.alpha(dim).then(if (enabled) Modifier else Modifier.noTaps())) {
                PreviewButtons()
                if (!isDefault) {
                    Heading("Profile")
                    ProfileIdentity(
                        this@SettingsActivity, profile,
                        onRenamed = { title = it },
                        onChange = { revision++ },
                        onDeleted = { editing = null },
                    )
                }
                ModeCard()
                if (!isDefault) {
                    Heading("Connection")
                    HeadingNote("The head units that use this profile")
                    SettingsCard()
                }
                Heading("Phone Remote")
                HeadingNote("What controls to show on the phone during a session")
                RemoteCard()
                Heading("Switchgear")
                HeadingNote("How vehicle switchgear is mapped")
                SwitchgearCard(this@SettingsActivity)
                if (SlipstreamMode.isOn(this@SettingsActivity)) {
                    Heading("Slipstream mode")
                    SlipstreamModeCard()
                    Heading("Home screen")
                    LauncherCard(this@SettingsActivity) { revision++ }
                    Heading("System bar")
                    HeadingNote("A bar along the bottom of the head unit's screen")
                    SystemBarCard()
                } else if (AndroidAuto.installed(this@SettingsActivity)) {
                    Heading("Android Auto")
                    AndroidAutoCard()
                }
            }
        } } }
    }

    /** Taps kept from what's inside; scrolling past still works. */
    private fun Modifier.noTaps(): Modifier = pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { if (it.changedToDown()) it.consume() }
            }
        }
    }

    /** What the head unit gets; a change takes effect mid-session. */
    @Composable
    private fun ModeCard() {
        val slipstream = SlipstreamMode.isOn(this)
        Heading("Mode")
        SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
            listOf(
                Triple(true, "Slipstream", "Dual screen UI. Custom UI on head unit, phone becomes remote. Runs apps the same as phone."),
                Triple(false, "Android Auto", "Simplified car-centric UI, restricted app support"),
            ).forEach { (on, title, description) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(slipstream == on, role = Role.RadioButton) {
                            SlipstreamMode.setOn(this@SettingsActivity, on, "settings")
                            revision++
                        }
                        .padding(start = 8.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    RadioButton(selected = slipstream == on, onClick = null, modifier = Modifier.padding(12.dp))
                    Column(Modifier.padding(top = 10.dp)) {
                        Text(title, style = MaterialTheme.typography.bodyLarge)
                        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    /** One line per thing still missing; the card goes when nothing is. */
    @Composable
    private fun SetupCard(steps: List<Step>) {
        val colors = MaterialTheme.colorScheme
        SectionCard(
            colors.tertiaryContainer,
            padding = PaddingValues(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        ) {
            steps.forEachIndexed { index, step ->
                Row(
                    Modifier.padding(top = if (index == 0) 0.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        step.text,
                        color = colors.onTertiaryContainer,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f).padding(end = 4.dp),
                    )
                    IconButton(onClick = { help = step.help }) {
                        Icon(
                            painterResource(R.drawable.ic_sl_info),
                            contentDescription = "How to",
                            tint = colors.onTertiaryContainer,
                        )
                    }
                    FilledButton(step.action, step.onClick)
                }
            }
        }
    }

    private fun setupSteps(): List<Step> = SetupIssue.of(this).map { issue ->
        val text = issue.text
        when (issue) {
            SetupIssue.SHIZUKU_MISSING -> Step(text, "Install", SetupHelp.installShizuku, ::installShizuku)
            SetupIssue.SHIZUKU_STOPPED -> Step(text, "Open", SetupHelp.shizukuStopped) {
                packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let(::startActivity)
            }
            SetupIssue.SHIZUKU_DENIED -> Step(text, "Allow", SetupHelp.allowShizuku) {
                Shizuku.requestPermission(REQUEST_SHIZUKU)
            }
            SetupIssue.ANDROID_AUTO_MISSING -> Step(text, "Install", SetupHelp.installAndroidAuto) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${AndroidAuto.PACKAGE}")))
            }
            SetupIssue.ANDROID_AUTO_SERVER -> Step(text, "Open", SetupHelp.headUnitServer) {
                startActivity(AndroidAuto.settings())
            }
            SetupIssue.PERMISSIONS -> Step(text, "Allow", SetupHelp.permissions) {
                requestPermissions(PERMISSIONS, REQUEST_PERMISSIONS)
            }
            SetupIssue.BLUETOOTH_OFF -> Step(text, "Turn on", SetupHelp.bluetooth) {
                startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            }
            // Excluding an app is the VPN app's own setting; Android's VPN page only has on/off.
            SetupIssue.TAILSCALE -> Step(text, "Tailscale", SetupHelp.tailscale) {
                packageManager.getLaunchIntentForPackage(SetupIssue.TAILSCALE_PACKAGE)?.let(::startActivity)
            }
            SetupIssue.VPN -> Step(text, "VPN", SetupHelp.vpn) {
                startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
            }
        }
    }

    /** First-time pairing, step by step: the head unit searches, the phone is found, codes match. */
    @Composable
    private fun PairCard() {
        val colors = MaterialTheme.colorScheme
        SectionCard(
            colors.primaryContainer,
            padding = PaddingValues(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_sl_bluetooth), null,
                    Modifier.size(20.dp), tint = colors.onPrimaryContainer,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Pair your head unit",
                    color = colors.onPrimaryContainer,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            listOf(
                "On the head unit, add a phone",
                "Make this phone visible",
                "Pick it on the head unit, and confirm the code",
            ).forEachIndexed { index, step ->
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${index + 1}",
                        color = colors.onTertiary,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .size(22.dp)
                            .background(colors.tertiary, CircleShape)
                            .wrapContentSize(Alignment.Center),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(step, color = colors.onPrimaryContainer, fontSize = 15.sp)
                }
            }
            Row(Modifier.padding(top = 14.dp)) {
                FilledButton("Make visible") {
                    startActivity(
                        Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, DISCOVERABLE_SECONDS),
                    )
                }
                PlainButton("Bluetooth settings") {
                    startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            }
        }
    }

    /** Each a row showing its current value, opening its choices. */
    @Composable
    private fun SettingsCard() {
        SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
            HeadUnitsRow { revision++ }
        }
    }

    /** Whether profile [id]'s head units connect at all; the default's being any without a profile. */
    @Composable
    private fun EnabledSwitch(id: String, isDefault: Boolean) {
        val context = this
        val enabled = Profiles.enabled(context, id)
        val note = when {
            isDefault && enabled -> "Connect to any device"
            isDefault -> "Don't connect to devices without a profile"
            enabled -> "Connect to devices in this profile"
            else -> "Don't connect to devices in this profile"
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Switch) {
                    Profiles.setEnabled(context, id, !enabled)
                    revision++
                }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Enabled", style = MaterialTheme.typography.titleMedium)
                Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RowSwitch(enabled)
        }
    }

    /** Which controls the phone remote shows during a session, in either mode. */
    @Composable
    private fun RemoteCard() {
        val context = this
        SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
            for (control in RemoteControl.entries) {
                if (control == RemoteControl.APPS && !SlipstreamMode.isOn(context)) continue
                val shown = control.shown(context)
                ListRow(Leading.Glyph(control.icon), control.title, trailing = { RowSwitch(shown) }) {
                    control.setShown(context, !shown)
                    revision++
                }
            }
        }
    }

    /** The profile's head unit display and phone remote, previewed on the phone. */
    @Composable
    private fun PreviewButtons() {
        val context = this
        Row(Modifier.padding(start = 16.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (SlipstreamMode.isOn(context)) {
                FilledButton("Preview Display") { startActivity(Profiles.editing(context, Intent(context, PreviewActivity::class.java))) }
            }
            FilledButton("Preview Phone Remote") { PhoneRemoteActivity.preview(context) }
        }
    }

    /** What only Slipstream mode uses: the head unit's screen, its apps and its controls. */
    @Composable
    private fun SlipstreamModeCard() {
        SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
            OnConnectRow()
            ScaleRow { revision++ }
        }
    }

    /** Whether the [SystemBar] shows, and what's on it. */
    @Composable
    private fun SystemBarCard() {
        val context = this
        fun changed() {
            Session.current?.systemBarChanged()
            revision++
        }
        val on = SystemBar.isOn(context)
        SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
            ListRow(Leading.Glyph(R.drawable.ic_sl_screen), "Show system bar", trailing = { RowSwitch(on) }) {
                SystemBar.setOn(context, !on)
                changed()
            }
            if (on) BarSizeRow { revision++ }
            for (part in SystemBar.Part.entries) {
                val shown = part.shown(context)
                val icon = when (part) {
                    SystemBar.Part.BUTTONS -> R.drawable.ic_sl_home
                    SystemBar.Part.SIGNAL -> R.drawable.ic_sl_signal
                    SystemBar.Part.BATTERY -> R.drawable.ic_sl_battery
                    SystemBar.Part.TEMPERATURE -> R.drawable.ic_sl_thermometer
                }
                ListRow(Leading.Glyph(icon), part.title, trailing = { RowSwitch(shown) }, enabled = on) {
                    part.setShown(context, !shown)
                    changed()
                }
            }
        }
    }

    @Composable
    private fun AndroidAutoCard() {
        val icon = remember {
            try {
                packageManager.getApplicationIcon(AndroidAuto.PACKAGE)
            } catch (e: PackageManager.NameNotFoundException) {
                null
            }
        }
        SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
            ListRow(Leading.Picture(icon), "Android Auto settings", "Where its head unit server starts") {
                startActivity(AndroidAuto.settings())
            }
        }
    }

    @Composable
    private fun HelpCard() {
        val context = this
        SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
            ListRow(Leading.Glyph(R.drawable.ic_sl_share), "Send logs", "Report a problem") {
                dialog = Dialog.LOGS
            }
            if (Reports.configured(context)) {
                val reports = Profiles.global(context).getBoolean(Reports.PREF, true)
                ListRow(
                    Leading.Glyph(R.drawable.ic_sl_shield), "Send crash reports",
                    "Automatically, through Sentry", trailing = { RowSwitch(reports) },
                ) {
                    Profiles.global(context).edit().putBoolean(Reports.PREF, !reports).apply()
                    Reports.apply(context)
                    revision++
                }
            }
        }
    }

    /** The logs say more than their name suggests, so the sender knows before they go. */
    @Composable
    private fun SendLogsDialog() {
        val upload = remember { Reports.on() }
        var description by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Send logs?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        "A few days of logs, with head unit names and Bluetooth addresses." +
                            if (upload) "" else " Send only to whoever's looking into it.",
                    )
                    if (upload) {
                        OutlinedTextField(
                            description,
                            { description = it },
                            placeholder = { Text("What happened, and when?") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    sendLogs(if (upload) description.trim() else "", !upload)
                }) { Text("Send") }
            },
            dismissButton = {
                Row {
                    if (upload) {
                        TextButton(onClick = {
                            dialog = null
                            sendLogs(description.trim(), true)
                        }) { Text("Email") }
                    }
                    TextButton(onClick = { dialog = null }) { Text("Cancel") }
                }
            },
        )
    }

    private fun sendLogs(description: String, email: Boolean) {
        Toast.makeText(this, "Gathering logs…", Toast.LENGTH_SHORT).show()
        Thread({
            try {
                val share = LogBundle.send(this, description, email)
                runOnUiThread {
                    if (share != null) {
                        startActivity(share)
                    } else {
                        Toast.makeText(this, "Logs sent. Thanks!", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: java.io.IOException) {
                runOnUiThread {
                    Toast.makeText(this, "Couldn't gather the logs: ${e.message}", Toast.LENGTH_LONG)
                        .show()
                }
            }
        }, "slipstream-logs").start()
    }

    /** Shizuku-Next's latest release: Shizuku's package and API, still maintained. */
    private fun installShizuku() {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/rushiranpise/Shizuku-Next/releases/latest")))
    }

    /** With Shizuku: grant what's missing and switch Bluetooth on, unasked. */
    private fun autoSetUp() {
        val grant = !permissionsGranted()
        // Tried once a visit: refresh() follows, and one refused mustn't loop.
        // The launcher's now-playing panel needs a notification listener to see media sessions.
        val media = ComponentName(this, "io.github.cfraz89.slipstream.launcher.MediaListener")
        val listener = !getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(media)
        val optional = !optionalTried && (!granted(OPTIONAL_PERMISSIONS) || listener)
        val bluetooth = !bluetoothOn()
        if (settingUp || !(grant || optional || bluetooth) || !ShizukuDisplay.available()) return
        settingUp = true
        optionalTried = true
        Thread({
            ShizukuDisplay.setUp(packageName, PERMISSIONS + OPTIONAL_PERMISSIONS, bluetooth,
                if (listener) media.flattenToString() else null)
            runOnUiThread {
                settingUp = false
                refresh()
            }
        }, "slipstream-setup").start()
    }

    private fun permissionsGranted() = SetupIssue.permissionsGranted(this)

    private fun granted(permissions: Array<String>) =
        permissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun bluetoothOn(): Boolean = SetupIssue.bluetoothOn(this)
}
