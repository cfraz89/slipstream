package io.github.cfraz89.slipstream

import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.annotation.StringRes
import io.github.cfraz89.slipstream.aa.AndroidAuto
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.ui.R as UiR

/** Every device seen or paired. */
fun listedDevices(context: Context): List<KnownDevice> {
    val known = Devices.all(context)
    return known + pairedDevices(context)
        .filter { (_, address) -> known.none { it.address.equals(address, ignoreCase = true) } }
        .map { (name, address) -> KnownDevice(address, name) }
}

@Composable
fun DevicesList(devices: List<KnownDevice>, onOpen: (String) -> Unit) {
    for (device in devices) {
        val name = device.name.takeIf { it != device.title }
        ListItem(
            onClick = { onOpen(device.address) },
            leadingContent = { GlyphBadge(device.shownIcon.res) },
            supportingContent = name?.let { { Text(it) } },
            trailingContent = if (!device.enabled) null else ({
                Icon(painterResource(UiR.drawable.ic_sl_autoconnect), stringResource(R.string.autoconnect))
            }),
            shapes = ListItemDefaults.segmentShapes(), colors = ListItemDefaults.segmentColors(),
        ) { Text(device.title) }
    }
}

@Composable
fun NoDevices() {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(144.dp)) {
            Box(
                Modifier.fillMaxSize().clip(CircleShape).background(colors.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(UiR.drawable.ic_sl_bike), null, Modifier.size(72.dp), tint = colors.primary)
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.tertiaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(UiR.drawable.ic_sl_bluetooth), null, Modifier.size(24.dp), tint = colors.onTertiaryContainer)
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.no_paired_devices), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.pair_from_home),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
fun ProfilesList(context: Context, onOpen: (String) -> Unit) {
    val default = Profiles.default(context).id
    for (profile in Profiles.all(context)) {
        val devices = if (profile.id == default) null else devicesSummary(context, profile.id)
        ListItem(
            onClick = { onOpen(profile.id) },
            leadingContent = { ProfileMiniature(context, profile.id) },
            supportingContent = devices?.let {
                {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(UiR.drawable.ic_sl_bluetooth), null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(it)
                    }
                }
            },
            trailingContent = { Chevron() },
            shapes = ListItemDefaults.segmentShapes(), colors = ListItemDefaults.segmentColors(),
        ) { Text(profile.name) }
    }
}

/** Turning it on while listening goes through the service, which connects the device if it's linked. */
fun setAutoconnect(context: Context, device: KnownDevice, on: Boolean) {
    if (on && SlipstreamMode.isListening(context)) SlipstreamMode.tell(context, SlipstreamService.ACTION_AUTOCONNECT, device.address)
    Devices.setEnabled(context, device.address, device.name, on)
}

/** Android's asynchronous about unpairing. */
private const val UNPAIR_MS = 5_000L

/** Unpairs the device and forgets its settings; false where it's still paired, or that can't be read. Blocks. */
fun removeDevice(context: Context, address: String): Boolean {
    fun paired() = Profiles.bonded(context)?.any { it.address.equals(address, ignoreCase = true) } != false
    if (SlipstreamMode.isListening(context)) SlipstreamMode.tell(context, SlipstreamService.ACTION_FORGET, address)
    if (paired()) {
        if (!Shell.unpairDevice(address)) return false
        val until = SystemClock.uptimeMillis() + UNPAIR_MS
        while (paired()) {
            if (SystemClock.uptimeMillis() > until) return false
            Thread.sleep(100)
        }
    }
    Devices.forget(context, address)
    return true
}

/** The name saves as it's typed; blank goes back to the device's own. */
@Composable
fun DeviceSettings(context: Context, device: KnownDevice, onRenamed: (String) -> Unit, onChange: () -> Unit) {
    var label by remember(device.address) { mutableStateOf(device.label.orEmpty()) }
    Column(verticalArrangement = Arrangement.spacedBy(SECTION_GAP)) {
        SegmentedList {
            ListItem(
                checked = device.enabled,
                onCheckedChange = {
                    setAutoconnect(context, device, it)
                    onChange()
                },
                trailingContent = { RowSwitch(device.enabled) },
                shapes = ListItemDefaults.segmentShapes(), colors = ListItemDefaults.segmentColors(),
            ) { Text(stringResource(R.string.autoconnect)) }
            SupportsAndroidAutoRow(context, device, onChange)
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(UiR.drawable.ic_sl_bluetooth),
                    stringResource(R.string.bluetooth_name),
                    Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(device.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextField(
                label,
                {
                    label = it
                    Devices.edit(context, device.address, device.name) { d -> d.copy(label = it.trim().ifEmpty { null }) }
                    onRenamed(it)
                },
                Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.name)) },
                placeholder = { Text(device.name) },
                singleLine = true,
            )
        }
        Section(R.string.icon) {
            IconChooser(device.shownIcon) { icon ->
                Devices.edit(context, device.address, device.name) { it.copy(icon = icon) }
                onChange()
            }
        }
        Section(R.string.sound, R.string.no_sound_support.takeIf { SoundOutput.DEVICE !in device.soundOutputs }) {
            ConnectedChoice(
                SoundOutput.entries, device.soundOutput,
                { sound ->
                    Devices.edit(context, device.address, device.name) { it.picking(sound) }
                    onChange()
                },
                Modifier.fillMaxWidth(),
                fill = true,
                enabled = { it in device.soundOutputs },
            ) { sound ->
                val icon = when (sound) {
                    SoundOutput.DEVICE -> device.shownIcon.res
                    SoundOutput.PHONE -> UiR.drawable.ic_sl_phone
                }
                Icon(painterResource(icon), null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(sound.title))
            }
        }
    }
}

/** Cards to pick [device]'s profile from. */
@Composable
fun DeviceProfile(context: Context, device: KnownDevice, onChange: () -> Unit, onEditProfile: (String) -> Unit) {
    val current = Profiles.profileOf(context, device.address) ?: Profiles.default(context)
    fun assign(id: String) {
        Profiles.assign(context, device.address, device.name, id)
        onChange()
    }
    val config = LocalConfiguration.current
    BoxWithConstraints {
        val cardWidth = (maxWidth - CARD_GAP) / 2
        val miniature = cardWidth - CARD_PADDING * 2
        val profiles = Profiles.all(context)
        // This device's screen, else each profile's own.
        val panels = profiles.associate { it.id to (device.screen ?: previewPanel(context, it.id)) }
        val tallest = panels.values.maxOf { miniatureHeight(config, miniature, it) }
        val cardHeight = CARD_PADDING * 2 + tallest + CARD_NAME
        val cards = profiles.map { it as Profile? } + null
        Column(verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
            for (pair in cards.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                    for (profile in pair) {
                        val modifier = Modifier.width(cardWidth).height(cardHeight)
                        if (profile == null) {
                            NewProfileCard(modifier) {
                                val id = Profiles.add(context, "").id
                                assign(id)
                                onEditProfile(id)
                            }
                        } else {
                            ProfileCard(
                                context, profile, profile.id == current.id, miniature, panels.getValue(profile.id), modifier,
                                onPick = { assign(profile.id) },
                                onEdit = { onEditProfile(profile.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** As detected until the user sets it. */
@Composable
private fun SupportsAndroidAutoRow(context: Context, device: KnownDevice, onChange: () -> Unit) {
    val takes = remember(device) { Bluetooth.takesAndroidAuto(context, device.address) }
    ListItem(
        checked = takes == TakesAndroidAuto.YES,
        onCheckedChange = {
            Devices.setAndroidAuto(context, device.address, device.name, it)
            onChange()
        },
        leadingContent = { PictureBadge(androidAutoIcon(context)) },
        supportingContent = if (takes == TakesAndroidAuto.UNKNOWN) ({ Text(stringResource(R.string.not_detected)) }) else null,
        trailingContent = { RowSwitch(takes == TakesAndroidAuto.YES) },
        shapes = ListItemDefaults.segmentShapes(), colors = ListItemDefaults.segmentColors(),
    ) { Text(stringResource(R.string.supports_android_auto)) }
}

/** Null where it isn't installed. */
@Composable
private fun androidAutoIcon(context: Context) = remember {
    try {
        context.packageManager.getApplicationIcon(AndroidAuto.PACKAGE)
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }
}

/** For a phone that can't block only wireless Android Auto. */
@Composable
fun DisableAndroidAutoRow(context: Context) {
    val icon = androidAutoIcon(context)
    var disabling by remember { mutableStateOf(AndroidAutoBlocker.mayDisable(context) == true) }
    ListItem(
        checked = disabling,
        onCheckedChange = {
            AndroidAutoBlocker.setMayDisable(context, it)
            disabling = it
        },
        leadingContent = {
            Box(Modifier.size(40.dp)) {
                PictureBadge(icon)
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(4.dp, 4.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(UiR.drawable.ic_sl_pause),
                        null,
                        Modifier.size(12.dp),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
        },
        supportingContent = { Text(stringResource(R.string.disable_android_auto_detail)) },
        trailingContent = { RowSwitch(disabling) },
        shapes = ListItemDefaults.segmentShapes(), colors = ListItemDefaults.segmentColors(),
    ) { Text(stringResource(R.string.disable_android_auto)) }
}

@Composable
private fun ProfileCard(
    context: Context,
    profile: Profile,
    selected: Boolean,
    miniature: Dp,
    panel: Pair<Int, Int>,
    modifier: Modifier,
    onPick: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (selected) colors.secondaryContainer else colors.surfaceContainer)
            .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier)
            .clickable(onClick = onPick)
            .padding(start = CARD_PADDING, end = CARD_PADDING, top = CARD_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ProfileMiniature(context, profile.id, miniature, panel)
        Row(Modifier.fillMaxWidth().height(CARD_NAME), verticalAlignment = Alignment.CenterVertically) {
            Text(
                profile.name,
                Modifier.weight(1f).padding(start = 4.dp),
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Tooltipped(stringResource(R.string.edit_profile)) {
                IconButton(onEdit, Modifier.size(40.dp)) {
                    Icon(
                        painterResource(UiR.drawable.ic_sl_edit), stringResource(R.string.edit_named, profile.name),
                        Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NewProfileCard(modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .border(1.dp, colors.outlineVariant, shape)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(UiR.drawable.ic_sl_add), null, tint = colors.tertiary)
        Text(stringResource(R.string.new_profile), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
    }
}

private val CARD_GAP = 12.dp
private val CARD_PADDING = 12.dp
private val CARD_NAME = 48.dp

@Composable
private fun Section(@StringRes title: Int, @StringRes note: Int? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(HEADING_GAP)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Heading(stringResource(title), Modifier)
            note?.let { HeadingNote(stringResource(it), Modifier) }
        }
        content()
    }
}

private val SECTION_GAP = 24.dp

@Composable
fun IconChooser(selected: DeviceIcon, onPick: (DeviceIcon) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (choice in DeviceIcon.entries) {
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (choice == selected) colors.secondaryContainer else colors.surfaceContainerHigh)
                    .clickable { onPick(choice) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(painterResource(choice.res), null)
                Text(stringResource(choice.title), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Not for the default. The name saves as it's typed. */
@Composable
fun ProfileIdentity(context: Context, profile: Profile, onRenamed: (String) -> Unit) {
    var name by remember(profile.id) { mutableStateOf(profile.name) }
    OutlinedTextField(
        name,
        {
            name = it
            Profiles.rename(context, profile.id, it)
            onRenamed(it)
        },
        Modifier.fillMaxWidth().padding(16.dp),
        label = { Text(stringResource(R.string.name)) },
        singleLine = true,
    )
}

/** For the top bar. */
@Composable
fun RemoveDeviceButton(device: KnownDevice, removing: Boolean, onRemove: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    val label = stringResource(R.string.remove_device)
    Tooltipped(label) {
        IconButton(onClick = { confirming = true }, enabled = !removing) {
            Icon(painterResource(UiR.drawable.ic_sl_delete), label)
        }
    }
    if (confirming) RemoveDeviceDialog(device.title, { confirming = false }, onRemove)
}

@Composable
fun RemoveDeviceDialog(title: String, onDismiss: () -> Unit, onRemove: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.remove_ask, title)) },
    text = { Text(stringResource(R.string.remove_device_detail)) },
    confirmButton = {
        TextButton(onClick = {
            onDismiss()
            onRemove()
        }) { Text(stringResource(R.string.remove)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
)

fun cantUnpair(title: String) = wording(R.string.cant_unpair, title)

/** For the top bar. Not for the default. */
@Composable
fun DeleteProfileButton(context: Context, profile: Profile, onDeleted: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    val label = stringResource(R.string.delete_profile)
    Tooltipped(label) {
        IconButton(onClick = { confirming = true }) {
            Icon(painterResource(UiR.drawable.ic_sl_delete), label)
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.delete_ask, profile.name)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    Profiles.remove(context, setOf(profile.id))
                    DisplayStills.forget(context, profile.id)
                    onDeleted()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
