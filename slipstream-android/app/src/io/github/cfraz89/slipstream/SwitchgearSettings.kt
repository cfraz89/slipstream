@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlinx.coroutines.delay

private val motion: MotionScheme
    @Composable get() = MaterialTheme.motionScheme
private val PAD_HEIGHT = 240.dp
private val LAYOUT_ICON = 40.dp
/** How far a pad's middle button stands out from the rest. */
private const val MIDDLE = 0.16f
/** How long a press on the device lights its button. */
private const val LIT_MS = 500L

/** How a button is pressed. */
private enum class Gesture(val title: String) {
    PRESS("Press"), DOUBLE("Press twice"), HOLD("Hold");

    fun of(mode: Mapping, input: Input) = when (this) {
        PRESS -> mode.action(input)
        DOUBLE -> mode.doublePress[input] ?: Action.NONE
        HOLD -> mode.longPress[input] ?: Action.NONE
    }

    fun set(mode: Mapping, input: Input, action: Action): Mapping {
        fun Map<Input, Action>.with() = if (action == Action.NONE) this - input else this + (input to action)
        return when (this) {
            PRESS -> mode.copy(actions = mode.actions + (input to action))
            DOUBLE -> mode.copy(doublePress = mode.doublePress.with())
            HOLD -> mode.copy(longPress = mode.longPress.with())
        }
    }
}

/** As the sheet lists them, with what isn't plain from the name. */
private val CHOICES = listOf(
    "On screen" to listOf(
        Action.PREVIOUS to "Steps back through everything on screen",
        Action.NEXT to "Steps through everything on screen",
        Action.SELECT to null,
        Action.BACK to null,
    ),
    "Arrows" to listOf(Action.UP to null, Action.DOWN to null, Action.LEFT to null, Action.RIGHT to null),
    "Music" to listOf(Action.PREVIOUS_TRACK to null, Action.NEXT_TRACK to null),
    "Slipstream" to listOf(
        Action.OVERLAY to "Apps, notifications, media and modes",
        Action.VOICE to null,
        Action.NONE to null,
    ),
)

@Composable
fun SwitchgearRow(context: Context, device: KnownDevice) {
    var open by remember { mutableStateOf(false) }
    val summary = remember(open) {
        when (Mappings.buttons(context, device.address)) {
            DeviceButtons.None -> "Touchscreen only"
            is DeviceButtons.Unsure -> "Choose the buttons it has"
            else -> Mappings.controls(context, device.address).modes.joinToString(" · ") { it.name }
        }
    }
    ListItem(
        onClick = { open = true },
        leadingContent = { GlyphBadge(R.drawable.ic_sl_dpad) },
        supportingContent = { Text(summary) },
        trailingContent = { Chevron() },
        shapes = ListItemDefaults.segmentShapes(),
        colors = ListItemDefaults.segmentColors(),
    ) { Text("Switchgear") }
    if (open) SwitchgearScreen(context, device) { open = false }
}

@Composable
private fun SwitchgearScreen(context: Context, device: KnownDevice, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Page({ TopBar("Switchgear", onClose, subtitle = device.title) }) {
            var buttons by remember { mutableStateOf(Mappings.buttons(context, device.address)) }
            var choosing by remember { mutableStateOf(false) }
            val layouts = remember { Mappings.layouts(context, device.address) }
            val at = buttons
            if (choosing || at is DeviceButtons.Unsure) {
                LayoutChoice(layouts, (at as? DeviceButtons.Known)?.layout) { chosen ->
                    Mappings.chooseLayout(context, device.address, chosen)
                    Overlay.readControls(context)
                    buttons = Mappings.buttons(context, device.address)
                    choosing = false
                }
            } else {
                LayoutRow(at, if (layouts.size > 1) ({ choosing = true }) else null)
                if (at !is DeviceButtons.None) key(at.layout?.id) { ModesEditor(context, device.address) }
            }
            var replayed by remember { mutableStateOf(false) }
            SegmentedList(Modifier.padding(top = 24.dp)) {
                ListItem(
                    onClick = {
                        Overlay.replayTip(context)
                        replayed = true
                    },
                    leadingContent = { GlyphBadge(UiR.drawable.ic_sl_info) },
                    trailingContent = {
                        AnimatedVisibility(replayed) { Icon(painterResource(UiR.drawable.ic_sl_check), "Done", tint = MaterialTheme.colorScheme.primary) }
                    },
                    shapes = ListItemDefaults.segmentShapes(),
                    colors = ListItemDefaults.segmentColors(),
                ) { Text(if (replayed) "Tip will show in the overlay" else "Show the tip again") }
            }
        }
    }
}

/** For a pad on a segment. */
@Composable
private fun padColors() = MaterialTheme.colorScheme.run {
    PadColors(inverseSurface, lerp(inverseSurface, inverseOnSurface, MIDDLE), inverseOnSurface, inversePrimary, inverseSurface)
}

/** The input last pressed on the device, for a moment. */
@Composable
private fun litInput(): Input? {
    var lit by remember { mutableStateOf<Input?>(null) }
    val pressed = Switchgear.pressed
    // One already there when the screen opens is old.
    val first = remember { pressed }
    LaunchedEffect(pressed) {
        if (pressed == null || pressed === first) return@LaunchedEffect
        lit = pressed.input
        delay(LIT_MS)
        lit = null
    }
    return lit
}

/** [onChange] is null with no other layout to choose. */
@Composable
private fun LayoutRow(buttons: DeviceButtons, onChange: (() -> Unit)?) {
    val layout = (buttons as? DeviceButtons.Known)?.layout
    val picture: @Composable () -> Unit = {
        if (layout == null) GlyphBadge(UiR.drawable.ic_sl_info)
        else PadPicture(layout.shape, layout.places.keys, emptySet(), padColors(), Modifier.size(LAYOUT_ICON), marked = false)
    }
    val how = when (buttons) {
        is DeviceButtons.Known -> when (buttons.by) {
            DeviceButtons.By.MODEL -> "From its model"
            DeviceButtons.By.INPUTS -> "From the buttons it says it has"
            DeviceButtons.By.USER -> "Chosen by you"
        }
        DeviceButtons.Unheard -> "Found when it next connects"
        else -> null
    }
    val title = layout?.name ?: if (buttons is DeviceButtons.None) "No buttons, just a touchscreen" else "Buttons not known yet"
    SegmentedList(Modifier.padding(bottom = 24.dp)) {
        ListItem(
            onClick = onChange ?: {},
            enabled = onChange != null || buttons !is DeviceButtons.Known,
            leadingContent = picture,
            supportingContent = how?.let { { Text(it) } },
            trailingContent = if (onChange == null) null else ({ Text("Change", color = MaterialTheme.colorScheme.primary) }),
            shapes = ListItemDefaults.segmentShapes(),
            colors = ListItemDefaults.segmentColors(),
        ) { Text(title) }
    }
}

/** Drawings of the [layouts] it could have, a press on the device lighting its button. */
@Composable
private fun LayoutChoice(layouts: List<SwitchgearLayout>, chosen: SwitchgearLayout?, onChoose: (SwitchgearLayout) -> Unit) {
    val lit = litInput()
    Heading("Which looks like yours?", Modifier)
    HeadingNote("Press its buttons to see them light up here")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in layouts.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (layout in row) {
                val on = layout.id == chosen?.id
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(28.dp))
                        .background(if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                        .selectable(on, role = Role.RadioButton) { onChoose(layout) }.padding(16.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
                ) {
                    PadPicture(layout.shape, layout.places.keys, layout.places.filterValues { it == lit }.keys, padColors(), Modifier.fillMaxWidth().aspectRatio(1f))
                    Text(layout.name, style = MaterialTheme.typography.titleMedium)
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

/** What the screen has open over it. */
private sealed interface Editing {
    data class Button(val input: Input) : Editing
    data object Name : Editing
    data object Add : Editing
}

@Composable
private fun ModesEditor(context: Context, address: String) {
    var controls by remember { mutableStateOf(Mappings.controls(context, address)) }
    var at by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    val mode = controls.modes[at.coerceIn(controls.modes.indices)]

    /** Runs [change], then shows the mode it returns. */
    fun edit(change: () -> Mapping?) {
        val shown = change()
        controls = Mappings.controls(context, address)
        at = controls.modes.indexOfFirst { it.id == shown?.id }.coerceAtLeast(0)
        Overlay.readControls(context)
    }
    fun move(to: Int) = edit {
        Mappings.setModes(context, address, controls.modes.toMutableList().apply { add(to, removeAt(at)) })
        mode
    }

    Heading(
        "Modes",
        if (controls.modes.size > 1) {
            "Change in the overlay, or with the Button mode module. Apps start in ${controls.modes.first().name}, then keep the last one used"
        } else {
            "What the buttons do. Add another to change between them"
        },
    ) {
        Tooltipped("Add a mode") {
            IconButton({ editing = Editing.Add }) { Icon(painterResource(UiR.drawable.ic_sl_add), "Add a mode") }
        }
    }
    if (controls.modes.size > 1) {
        ConnectedChoice(
            controls.modes.indices.toList(), at, { at = it },
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 16.dp),
        ) { Text(controls.modes[it].name) }
    }
    if (controls.opener(mode) == null) {
        SectionCard(MaterialTheme.colorScheme.errorContainer, Modifier.padding(bottom = 16.dp)) {
            ListItem(
                leadingContent = { GlyphBadge(UiR.drawable.ic_sl_warning) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            ) { Text("No button opens the overlay", color = MaterialTheme.colorScheme.onErrorContainer) }
        }
    }

    val motion = motion
    AnimatedContent(
        at,
        transitionSpec = {
            val way = if (targetState > initialState) 1 else -1
            (slideInHorizontally(motion.defaultSpatialSpec()) { way * it / 3 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                (slideOutHorizontally(motion.defaultSpatialSpec()) { -way * it / 3 } + fadeOut(motion.fastEffectsSpec()))
        },
        label = "mode",
    ) { shown ->
        SegmentedList {
            PadEditor(controls, controls.modes.getOrNull(shown) ?: mode, (editing as? Editing.Button)?.input) { editing = Editing.Button(it) }
        }
    }

    SegmentedList(Modifier.padding(top = 24.dp).animateContentSize(motion.defaultSpatialSpec())) {
        ActionRow("Rename ${mode.name}", UiR.drawable.ic_sl_edit) { editing = Editing.Name }
        if (at > 0) ActionRow("Move earlier", UiR.drawable.ic_sl_arrow_back) { move(at - 1) }
        if (Mappings.original(context, address, mode) != null) {
            ActionRow("Reset", UiR.drawable.ic_sl_reset) { edit { Mappings.reset(context, address, mode) } }
        }
        if (controls.modes.size > 1) ActionRow("Remove", UiR.drawable.ic_sl_delete) {
            edit {
                Mappings.setModes(context, address, controls.modes - mode)
                null
            }
        }
    }

    when (val open = editing) {
        null -> {}
        is Editing.Button -> ButtonSheet(controls, mode, open.input, { editing = null }) { changed ->
            edit { Mappings.change(context, address, mode, changed) }
        }
        Editing.Name -> NameDialog(mode.name, { editing = null }) { name ->
            edit { Mappings.change(context, address, mode, mode.copy(name = name)) }
        }
        Editing.Add -> AddDialog(Mappings.addable(context, address), { editing = null }) { added ->
            edit {
                if (added == null) {
                    Mappings.add(context, address, mode, "Mode ${controls.modes.size + 1}")
                } else {
                    Mappings.setModes(context, address, controls.modes + added)
                    added
                }
            }
        }
    }
}

@Composable
private fun ActionRow(title: String, icon: Int, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        leadingContent = { GlyphBadge(icon) },
        shapes = ListItemDefaults.segmentShapes(),
        colors = ListItemDefaults.segmentColors(),
    ) { Text(title) }
}

/** Segments for the device's buttons, laid out as on it, with what each does in [mode]. */
@Composable
private fun PadEditor(controls: Controls, mode: Mapping, open: Input?, onPick: (Input) -> Unit) {
    val layout = controls.layout
    val on = setOfNotNull(open, litInput())
    if (layout.places.isNotEmpty()) {
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        val look = CalloutLook(
            padColors(), colors.outline, colors.inverseOnSurface, colors.primary,
            type.labelLarge.copy(color = colors.onSurface), type.labelMedium.copy(color = colors.onSurfaceVariant),
        )
        Box(Modifier.segment().padding(16.dp)) {
            PadCallouts(
                layout.shape, controls.labels(mode), layout.places.filterValues { it in on }.keys, look,
                Modifier.fillMaxWidth().height(PAD_HEIGHT), onPick = { onPick(layout.places.getValue(it)) },
            ) { Text("Tap to change", style = type.labelMedium, color = colors.onSurfaceVariant) }
        }
    }
    for (input in layout.buttons) {
        val label = controls.label(mode, input)
        ListItem(
            onClick = { onPick(input) },
            leadingContent = input.icon?.let { { GlyphBadge(it) } },
            supportingContent = { Text((listOf(label.text) + label.more).joinToString(" · ")) },
            trailingContent = { Chevron() },
            shapes = ListItemDefaults.segmentShapes(),
            colors = ListItemDefaults.segmentColors(),
        ) {
            val color by animateColorAsState(
                if (input in on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                motion.fastEffectsSpec(), label = "lit",
            )
            Text(layout.title(input), color = color, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** What [input] does in [mode], each choice saved as it's made. */
@Composable
private fun ButtonSheet(controls: Controls, mode: Mapping, input: Input, onClose: () -> Unit, onChange: (Mapping) -> Unit) {
    var gesture by remember { mutableStateOf(Gesture.PRESS) }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Text(
            "${controls.layout.title(input)} in ${mode.name}",
            Modifier.padding(horizontal = pageMargin), style = MaterialTheme.typography.headlineSmall,
        )
        ConnectedChoice(
            Gesture.entries, gesture, { gesture = it },
            Modifier.fillMaxWidth().padding(horizontal = pageMargin, vertical = 16.dp), fill = true,
        ) { Text(it.title) }
        AnimatedContent(gesture, label = "gesture") { shown ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = pageMargin, end = pageMargin, bottom = 24.dp)) {
                val chosen = shown.of(mode, input)
                for ((group, actions) in CHOICES) {
                    Heading(group)
                    SegmentedList {
                        for ((action, detail) in actions) {
                            ListItem(
                                selected = action == chosen,
                                onClick = { onChange(shown.set(mode, input, action)) },
                                supportingContent = detail?.let { { Text(it) } },
                                trailingContent = {
                                    AnimatedVisibility(action == chosen, enter = fadeIn(motion.fastEffectsSpec()), exit = fadeOut(motion.fastEffectsSpec())) {
                                        Icon(painterResource(UiR.drawable.ic_sl_check), "Chosen", tint = MaterialTheme.colorScheme.primary)
                                    }
                                },
                                shapes = ListItemDefaults.segmentShapes(choice = true),
                                colors = ListItemDefaults.segmentColors(choice = true),
                            ) { Text(action.title) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NameDialog(name: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(name) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Mode name") },
        text = { OutlinedTextField(text, { text = it }, singleLine = true) },
        confirmButton = {
            TextButton(
                {
                    onSave(text.trim())
                    onClose()
                },
                enabled = text.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

/** [onAdd] is given null for a copy of the mode showing. */
@Composable
private fun AddDialog(modes: List<Mapping>, onClose: () -> Unit, onAdd: (Mapping?) -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Add a mode") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for (mode in modes + null) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
                            onAdd(mode)
                            onClose()
                        }.heightIn(min = 56.dp).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlyphBadge(if (mode == null) UiR.drawable.ic_sl_add else R.drawable.ic_sl_dpad)
                        Spacer(Modifier.width(16.dp))
                        Text(mode?.name ?: "Copy this one", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Cancel") } },
    )
}
