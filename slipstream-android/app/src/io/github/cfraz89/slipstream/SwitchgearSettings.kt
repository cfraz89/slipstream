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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlinx.coroutines.delay

private val motion: MotionScheme
    @Composable get() = MaterialTheme.motionScheme
private val RING = 176.dp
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
    "Slipstream" to listOf(
        Action.OVERLAY to "Apps, media and notifications. Again for the previous app",
        Action.VOICE to null,
        Action.NONE to null,
    ),
)

@Composable
fun SwitchgearRow(context: Context, device: KnownDevice) {
    var open by remember { mutableStateOf(false) }
    val modes = remember(open) {
        Mappings.pad(context, device.address)?.let { Mappings.controls(context, device.address).modes.map { it.name } }
    }
    ListItem(
        onClick = { open = true },
        leadingContent = { GlyphBadge(R.drawable.ic_sl_dpad) },
        supportingContent = { Text(modes?.joinToString(" · ") ?: "Touchscreen only") },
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
            if (Mappings.pad(context, device.address) == null) {
                SegmentedList {
                    ListItem(
                        leadingContent = { GlyphBadge(UiR.drawable.ic_sl_info) },
                        shapes = ListItemDefaults.segmentShapes(),
                        colors = ListItemDefaults.segmentColors(),
                    ) { Text("No buttons, just a touchscreen") }
                }
            } else {
                ModesEditor(context, device.address)
            }
            var replayed by remember { mutableStateOf(false) }
            SegmentedList(Modifier.padding(top = 24.dp)) {
                ListItem(
                    onClick = {
                        Overlay.replayGuide(context)
                        replayed = true
                    },
                    leadingContent = { GlyphBadge(UiR.drawable.ic_sl_info) },
                    trailingContent = {
                        AnimatedVisibility(replayed) { Icon(painterResource(UiR.drawable.ic_sl_check), "Done", tint = MaterialTheme.colorScheme.primary) }
                    },
                    shapes = ListItemDefaults.segmentShapes(),
                    colors = ListItemDefaults.segmentColors(),
                ) { Text(if (replayed) "Tips will show in the overlay" else "Show the tips again") }
            }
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
    val pad = controls.pad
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
        when {
            controls.switches -> "Hold ${pad.title(pad.centre!!).lowercase()} for the next mode. Apps start in ${controls.modes.first().name}, then keep the last one used"
            controls.modes.size > 1 -> "No middle button to change modes with"
            else -> "Add another to change between them by holding the middle button"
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
    if (controls.opener == null) {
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
        val on = controls.modes.getOrNull(shown) ?: mode
        SegmentedList {
            PadEditor(pad, controls.pressed(on), (editing as? Editing.Button)?.input) { editing = Editing.Button(it) }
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
private fun PadEditor(pad: Pad, mode: Mapping, open: Input?, onPick: (Input) -> Unit) {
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
    val places = pad.places
    val pick by rememberUpdatedState(onPick)
    val on = setOfNotNull(open, lit)
    if (places.isNotEmpty()) {
        Column(Modifier.segment().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Label(mode, pad.up, on, onPick)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Label(mode, pad.left, on, onPick) }
                val colors = MaterialTheme.colorScheme
                PadRing(
                    places.keys, places.filterValues { it in on }.keys, colors.onSurface, colors.primary, colors.onPrimary,
                    Modifier.size(RING).pointerInput(places) {
                        detectTapGestures { tap -> PadPlace.at(tap, size.width.toFloat(), places.keys)?.let { pick(places.getValue(it)) } }
                    },
                )
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { Label(mode, pad.right, on, onPick) }
            }
            Label(mode, pad.down, on, onPick)
        }
    }
    for (input in listOfNotNull(pad.centre) + pad.buttons) {
        ListItem(
            onClick = { onPick(input) },
            supportingContent = { Text(does(mode, input)) },
            trailingContent = { Chevron() },
            shapes = ListItemDefaults.segmentShapes(),
            colors = ListItemDefaults.segmentColors(),
        ) {
            val color by animateColorAsState(
                if (input in on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                motion.fastEffectsSpec(), label = "lit",
            )
            Text(pad.title(input), color = color, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** e.g. "Overlay · Hold: Next mode". */
private fun does(mode: Mapping, input: Input) = listOfNotNull(
    mode.action(input).title,
    mode.doublePress[input]?.let { "Twice: ${it.title}" },
    mode.longPress[input]?.let { "Hold: ${it.title}" },
).joinToString(" · ")

/** [input]'s action beside it on the pad. */
@Composable
private fun Label(mode: Mapping, input: Input?, lit: Set<Input>, onPick: (Input) -> Unit) {
    if (input == null) return
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (input in lit) colors.primaryContainer else colors.surfaceContainerHighest, motion.fastEffectsSpec(), label = "label")
    Column(
        Modifier.padding(4.dp).clip(RoundedCornerShape(16.dp)).background(fill).clickable { onPick(input) }
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp).animateContentSize(motion.fastSpatialSpec()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(mode.action(input).title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        for ((title, action) in listOf("Twice" to mode.doublePress[input], "Hold" to mode.longPress[input])) {
            if (action != null) {
                Text("$title: ${action.title}", style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = colors.onSurfaceVariant)
            }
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
            "${controls.pad.title(input)} in ${mode.name}",
            Modifier.padding(horizontal = pageMargin), style = MaterialTheme.typography.headlineSmall,
        )
        ConnectedChoice(
            Gesture.entries, gesture, { gesture = it },
            Modifier.fillMaxWidth().padding(horizontal = pageMargin, vertical = 16.dp), fill = true,
        ) { Text(it.title) }
        AnimatedContent(gesture, label = "gesture") { shown ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = pageMargin, end = pageMargin, bottom = 24.dp)) {
                if (shown == Gesture.HOLD && controls.switches && input == controls.pad.centre) {
                    SegmentedList {
                        ListItem(
                            leadingContent = { GlyphBadge(R.drawable.ic_sl_dpad) },
                            supportingContent = { Text("While there's more than one mode") },
                            shapes = ListItemDefaults.segmentShapes(),
                            colors = ListItemDefaults.segmentColors(),
                        ) { Text(Action.MODE.title) }
                    }
                    return@Column
                }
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
