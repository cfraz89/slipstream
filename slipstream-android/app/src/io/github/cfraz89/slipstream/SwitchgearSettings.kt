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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlinx.coroutines.delay

private val motion: MotionScheme
    @Composable get() = MaterialTheme.motionScheme
private val PAD_HEIGHT = 240.dp
private val TYPE_ICON = 40.dp
/** How far a pad's middle button stands out from the rest. */
private const val MIDDLE = 0.16f
/** How long a press on the device lights its button. */
private const val LIT_MS = 500L

private val Gesture.title get() = when (this) {
    Gesture.PRESS -> "Press"
    Gesture.TWICE -> "Press twice"
    Gesture.HOLD -> "Hold"
}

/** What [address]'s switchgear is, and its mappings: the one with the id [shown], else the first. */
@Composable
fun SwitchgearSettings(
    context: Context, address: String, shown: String?, onShow: (String) -> Unit, onEdit: (Mapping.Custom, Input) -> Unit,
) {
    var switchgear by remember { mutableStateOf(Mappings.switchgear(context, address)) }
    var choosing by remember { mutableStateOf(false) }
    val types = remember { Mappings.types(context, address) }
    val at = switchgear
    if (choosing || at is DeviceSwitchgear.Unsure) {
        TypeChoice(types, (at as? DeviceSwitchgear.Known)?.type) { chosen ->
            Mappings.chooseType(context, address, chosen)
            Overlay.readControls(context)
            switchgear = Mappings.switchgear(context, address)
            choosing = false
        }
    } else {
        TypeRow(at, if (types.size > 1) ({ choosing = true }) else null)
        if (at !is DeviceSwitchgear.None) key(at.type?.id) { MappingsEditor(context, address, shown, onShow, onEdit) }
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

/** [onChange] is null with no other type to choose. */
@Composable
private fun TypeRow(switchgear: DeviceSwitchgear, onChange: (() -> Unit)?) {
    val type = (switchgear as? DeviceSwitchgear.Known)?.type
    val (title, detail) = when (switchgear) {
        is DeviceSwitchgear.Known -> switchgear.type.name to switchgear.type.description
        is DeviceSwitchgear.None -> "Touchscreen only" to null
        else -> "Not known yet" to "Found when it next connects"
    }
    SegmentedList(Modifier.padding(bottom = 24.dp)) {
        ListItem(
            onClick = onChange ?: {},
            enabled = onChange != null || type == null,
            leadingContent = {
                if (type == null) GlyphBadge(UiR.drawable.ic_sl_info)
                else PadPicture(type.illustration, type.layout.pad.keys, emptySet(), padColors(), Modifier.size(TYPE_ICON), marked = false)
            },
            supportingContent = detail?.let { { Text(it) } },
            trailingContent = if (onChange == null) null else ({ Text("Change", color = MaterialTheme.colorScheme.primary) }),
            shapes = ListItemDefaults.segmentShapes(),
            colors = ListItemDefaults.segmentColors(),
        ) { Text(title) }
    }
}

/** Drawings of the [types] it could have, a press on the device lighting its button. */
@Composable
private fun TypeChoice(types: List<SwitchgearType>, chosen: SwitchgearType?, onChoose: (SwitchgearType) -> Unit) {
    val lit = litInput()
    Heading("Which looks like yours?", Modifier)
    HeadingNote("Press its buttons to see them light up here")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in types.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (type in row) {
                val on = type.id == chosen?.id
                val pad = type.layout.pad
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(28.dp))
                        .background(if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                        .selectable(on, role = Role.RadioButton) { onChoose(type) }.padding(16.dp),
                    Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally,
                ) {
                    PadPicture(type.illustration, pad.keys, pad.filterValues { it == lit }.keys, padColors(), Modifier.fillMaxWidth().aspectRatio(1f))
                    Text(type.name, style = MaterialTheme.typography.titleMedium)
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun MappingsEditor(
    context: Context, address: String, shown: String?, onShow: (String) -> Unit, onEdit: (Mapping.Custom, Input) -> Unit,
) {
    var controls by remember { mutableStateOf(Mappings.controls(context, address)) }
    val mapping = controls.mode(shown)
    val at = controls.modes.indexOf(mapping)

    fun edit(change: () -> Unit) {
        change()
        controls = Mappings.controls(context, address)
        Overlay.readControls(context)
    }
    fun add(from: Mapping?) = edit { onShow(Mappings.add(context, address, from).id) }

    Heading("Mappings", Modifier)
    HeadingNote(
        if (controls.modes.size > 1) {
            "Change in the overlay, or with the Button mode module. Apps start in ${controls.modes.first().name}, then keep the last one used"
        } else {
            "What the buttons do. Add another to change between them"
        },
    )
    if (controls.modes.size > 1) {
        ConnectedChoice(
            controls.modes.map { it.id }, mapping.id, onShow,
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 16.dp),
        ) { id -> Text(controls.mode(id).name) }
    }
    if (controls.opener(mapping) == null) {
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
        label = "mapping",
    ) { index ->
        SegmentedList {
            when (val here = controls.modes.getOrNull(index) ?: mapping) {
                is Mapping.BuiltIn -> ButtonsMap(controls, here, null)
                is Mapping.Custom -> ButtonsMap(controls, here) { onEdit(here, it) }
            }
        }
    }

    SegmentedList(Modifier.padding(top = 16.dp).animateContentSize(motion.defaultSpatialSpec())) {
        if (mapping is Mapping.Custom) {
            key(mapping.id) { NameField(mapping) { edit { Mappings.save(context, it) } } }
        }
        ActionRow("Copy ${mapping.name}", UiR.drawable.ic_sl_copy, "To change what its buttons do".takeIf { mapping is Mapping.BuiltIn }) { add(mapping) }
        if (at > 0) ActionRow("Move earlier", UiR.drawable.ic_sl_arrow_back) {
            edit { Mappings.setOrder(context, address, controls.modes.toMutableList().apply { add(at - 1, removeAt(at)) }) }
        }
        if (mapping is Mapping.Custom) DeleteRow(mapping) {
            edit {
                Mappings.delete(context, mapping)
                onShow(controls.modes[if (at > 0) at - 1 else 1].id)
            }
        }
    }
    SegmentedList(Modifier.padding(top = 24.dp)) {
        ActionRow("New mapping", UiR.drawable.ic_sl_add, "With nothing on its buttons") { add(null) }
    }
}

/** Saves as it's typed, unless it's blank. */
@Composable
private fun NameField(mapping: Mapping.Custom, onChange: (Mapping.Custom) -> Unit) {
    var name by remember { mutableStateOf(mapping.name) }
    Box(Modifier.segment().padding(16.dp)) {
        OutlinedTextField(
            name,
            {
                name = it
                if (it.isNotBlank()) onChange(mapping.copy(name = it.trim()))
            },
            Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true,
        )
    }
}

@Composable
private fun DeleteRow(mapping: Mapping.Custom, onDelete: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    ActionRow("Delete", UiR.drawable.ic_sl_delete) { confirming = true }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Delete ${mapping.name}?") },
            text = { Text("Other devices with this switchgear lose it too") },
            confirmButton = {
                TextButton({
                    confirming = false
                    onDelete()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton({ confirming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ActionRow(title: String, icon: Int, detail: String? = null, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        leadingContent = { GlyphBadge(icon) },
        supportingContent = detail?.let { { Text(it) } },
        shapes = ListItemDefaults.segmentShapes(),
        colors = ListItemDefaults.segmentColors(),
    ) { Text(title) }
}

/** Segments for the device's buttons, laid out as on it, with what each does in [mapping]. */
@Composable
private fun ButtonsMap(controls: Controls, mapping: Mapping, onPick: ((Input) -> Unit)?) {
    val layout = controls.layout
    val lit = litInput()
    if (layout.pad.isNotEmpty()) {
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        val look = CalloutLook(
            padColors(), colors.outline, colors.inverseOnSurface, colors.primary,
            type.labelLarge.copy(color = colors.onSurface), type.labelMedium.copy(color = colors.onSurfaceVariant),
        )
        Box(Modifier.segment().padding(16.dp)) {
            PadCallouts(
                controls.type.illustration, controls.labels(mapping), layout.pad.filterValues { it == lit }.keys, look,
                Modifier.fillMaxWidth().height(PAD_HEIGHT), onPick = onPick?.let { pick -> { pick(layout.pad.getValue(it)) } },
            ) { Text(if (onPick == null) "Built in" else "Tap to change", style = type.labelMedium, color = colors.onSurfaceVariant) }
        }
    }
    for (input in layout.beside) {
        val label = controls.label(mapping, input)
        val color by animateColorAsState(
            if (input == lit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            motion.fastEffectsSpec(), label = "lit",
        )
        val title = @Composable { Text(controls.type.title(input), color = color, fontWeight = FontWeight.SemiBold) }
        val icon: (@Composable () -> Unit)? = input.icon?.let { { GlyphBadge(it) } }
        val does = @Composable { Text((listOf(label.text) + label.more).joinToString(" · ")) }
        if (onPick == null) {
            ListItem(
                leadingContent = icon, supportingContent = does,
                shapes = ListItemDefaults.segmentShapes(), colors = ListItemDefaults.segmentColors(), content = title,
            )
        } else {
            ListItem(
                onClick = { onPick(input) }, leadingContent = icon, supportingContent = does, trailingContent = { Chevron() },
                shapes = ListItemDefaults.segmentShapes(), colors = ListItemDefaults.segmentColors(), content = title,
            )
        }
    }
}

/** What [input] does in [mapping] on the device at [address], each choice saved as it's made. */
@Composable
fun ButtonScreen(context: Context, address: String, mapping: Mapping.Custom, input: Input, onBack: () -> Unit) {
    var edited by remember { mutableStateOf(mapping) }
    var gesture by rememberSaveable { mutableStateOf(Gesture.PRESS) }
    val type = remember { Mappings.controls(context, address).type }
    val chosen = edited.action(input, gesture)
    fun choose(action: Action) {
        edited = edited.with(input, gesture, action)
        Mappings.save(context, edited)
        Overlay.readControls(context)
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopBar(type.title(input), onBack, subtitle = edited.name)
            ConnectedChoice(
                Gesture.entries, gesture, { gesture = it },
                Modifier.fillMaxWidth().padding(horizontal = pageMargin, vertical = 8.dp), fill = true,
            ) { Text(it.title) }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = pageMargin, end = pageMargin, top = 8.dp, bottom = 24.dp)) {
                SegmentedList { ActionChoice(Action.NONE, chosen, ::choose) }
                for (group in ActionGroup.entries) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp), Arrangement.spacedBy(2.dp)) {
                        Heading(group.title, Modifier)
                        group.note?.let { HeadingNote(it, Modifier) }
                    }
                    SegmentedList {
                        for (action in Action.entries) if (action.group == group) ActionChoice(action, chosen, ::choose)
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionChoice(action: Action, chosen: Action, onChoose: (Action) -> Unit) {
    ListItem(
        selected = action == chosen,
        onClick = { onChoose(action) },
        supportingContent = action.detail?.let { { Text(it) } },
        trailingContent = {
            AnimatedVisibility(action == chosen, enter = fadeIn(motion.fastEffectsSpec()), exit = fadeOut(motion.fastEffectsSpec())) {
                Icon(painterResource(UiR.drawable.ic_sl_check), "Chosen", tint = MaterialTheme.colorScheme.primary)
            }
        },
        shapes = ListItemDefaults.segmentShapes(choice = true),
        colors = ListItemDefaults.segmentColors(choice = true),
    ) { Text(action.title) }
}
