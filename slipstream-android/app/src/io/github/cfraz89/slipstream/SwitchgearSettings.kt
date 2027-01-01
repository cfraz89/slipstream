@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
    Gesture.PRESS -> R.string.press
    Gesture.TWICE -> R.string.press_twice
    Gesture.HOLD -> R.string.hold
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
            Dash.readControls(context)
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
fun litInput(): Input? {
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
        is DeviceSwitchgear.Known -> switchgear.type.name to
            if (switchgear.by == DeviceSwitchgear.By.OVERRIDE) R.string.switchgear_overridden else switchgear.type.description
        is DeviceSwitchgear.None -> R.string.touchscreen_only to null
        else -> R.string.switchgear_unknown to R.string.switchgear_unknown_detail
    }
    SegmentedList(Modifier.padding(bottom = 24.dp)) {
        ListItem(
            onClick = onChange ?: {},
            enabled = onChange != null || type == null,
            leadingContent = {
                if (type == null) GlyphBadge(UiR.drawable.ic_sl_info)
                else PadPicture(type.illustration, type.layout.pad.keys, emptySet(), padColors(), Modifier.size(TYPE_ICON), marked = false)
            },
            supportingContent = detail?.let { { Text(stringResource(it)) } },
            trailingContent = if (onChange == null) null else ({
                Text(stringResource(R.string.change), color = MaterialTheme.colorScheme.primary)
            }),
            shapes = ListItemDefaults.segmentShapes(),
            colors = ListItemDefaults.segmentColors(),
        ) { Text(stringResource(title)) }
    }
}

/** Drawings of the [types] it could have, a press on the device lighting its button. */
@Composable
private fun TypeChoice(types: List<SwitchgearType>, chosen: SwitchgearType?, onChoose: (SwitchgearType) -> Unit) {
    val lit = litInput()
    Heading(stringResource(R.string.which_switchgear), Modifier)
    HeadingNote(stringResource(R.string.which_switchgear_note))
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
                    Text(stringResource(type.name), style = MaterialTheme.typography.titleMedium)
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
        Dash.readControls(context)
    }
    fun add(from: Mapping?) = edit { onShow(Mappings.add(context, address, from).id) }

    Heading(stringResource(R.string.mappings), Modifier)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        ConnectedChoice(
            controls.modes.map { it.id }, mapping.id, onShow,
            Modifier.weight(1f, fill = false).horizontalScroll(rememberScrollState()),
        ) { id -> Text(controls.mode(id).title.text()) }
        AddMapping(controls.modes, ::add)
    }
    if (controls.opener(mapping) == null) {
        SectionCard(MaterialTheme.colorScheme.errorContainer, Modifier.padding(bottom = 16.dp)) {
            ListItem(
                leadingContent = { GlyphBadge(UiR.drawable.ic_sl_warning) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            ) { Text(stringResource(R.string.no_dash_button), color = MaterialTheme.colorScheme.onErrorContainer) }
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
        if (at > 0) ActionRow(R.string.move_earlier,UiR.drawable.ic_sl_arrow_back) {
            edit { Mappings.setOrder(context, address, controls.modes.toMutableList().apply { add(at - 1, removeAt(at)) }) }
        }
        if (mapping is Mapping.Custom) DeleteRow(mapping) {
            edit {
                Mappings.delete(context, mapping)
                onShow(controls.modes[if (at > 0) at - 1 else 1].id)
            }
        }
    }
}

/** Adds one starting as one of [mappings], or blank for null. */
@Composable
private fun AddMapping(mappings: List<Mapping>, onAdd: (Mapping?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    @Composable
    fun Item(title: String, from: Mapping?) = DropdownMenuItem(
        text = { Text(title) },
        onClick = {
            open = false
            onAdd(from)
        },
    )
    Box {
        val add = stringResource(R.string.add_mapping)
        Tooltipped(add) {
            FilledTonalIconButton({ open = true }) { Icon(painterResource(UiR.drawable.ic_sl_add), add) }
        }
        DropdownMenu(open, { open = false }) {
            Text(
                stringResource(R.string.mapping_start_from), Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            for (mapping in mappings) Item(mapping.title.text(), mapping)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Item(stringResource(R.string.mapping_blank), null)
        }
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
            Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true,
        )
    }
}

@Composable
private fun DeleteRow(mapping: Mapping.Custom, onDelete: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    ActionRow(R.string.delete, UiR.drawable.ic_sl_delete) { confirming = true }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.delete_ask, mapping.name)) },
            text = { Text(stringResource(R.string.mapping_delete_detail)) },
            confirmButton = {
                TextButton({
                    confirming = false
                    onDelete()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ActionRow(@StringRes title: Int, icon: Int, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        leadingContent = { GlyphBadge(icon) },
        shapes = ListItemDefaults.segmentShapes(),
        colors = ListItemDefaults.segmentColors(),
    ) { Text(stringResource(title)) }
}

/** The device's buttons drawn on a segment, with what each does in [mapping]. */
@Composable
private fun ButtonsMap(controls: Controls, mapping: Mapping, onPick: ((Input) -> Unit)?) {
    val layout = controls.layout
    val lit = litInput()
    val touch = onPick?.let { ButtonTouch.Pick(it) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val look = CalloutLook(
        padColors(), colors.outline, colors.inverseOnSurface, colors.primary,
        type.labelLarge.copy(color = colors.onSurface), type.labelMedium.copy(color = colors.onSurfaceVariant),
    )
    Column(Modifier.segment().padding(16.dp), Arrangement.spacedBy(8.dp)) {
        val title = @Composable {
            Text(
                stringResource(if (onPick == null) R.string.mapping_built_in else R.string.mapping_tap_to_change),
                style = type.labelMedium, color = colors.onSurfaceVariant,
            )
        }
        if (layout.pad.isEmpty()) {
            title()
        } else {
            PadCallouts(
                controls.type.illustration, controls.labels(mapping), layout.pad.filterValues { it == lit }.keys, look,
                Modifier.fillMaxWidth().height(PAD_HEIGHT), touch = touch?.named(layout.pad::getValue), title = title,
            )
        }
        KeyCallouts(sideKeys(controls, mapping, setOfNotNull(lit), touch), look)
    }
}

/** The buttons off the pad. */
fun sideKeys(controls: Controls, mapping: Mapping, lit: Set<Input>, touch: ButtonTouch<Input>?) = controls.layout.beside.map { input ->
    SideKey(input.title, input.mark, controls.label(mapping, input), input in lit, touch?.named { input })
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
        Dash.readControls(context)
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopBar(stringResource(type.title(input)), onBack, subtitle = edited.name)
            ConnectedChoice(
                type.gestures(input), gesture, { gesture = it },
                Modifier.fillMaxWidth().padding(horizontal = pageMargin, vertical = 8.dp), fill = true,
            ) { Text(stringResource(it.title)) }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = pageMargin, end = pageMargin, top = 8.dp, bottom = 24.dp)) {
                SegmentedList { ActionChoice(Action.NONE, chosen, ::choose) }
                for (group in ActionGroup.entries) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp), Arrangement.spacedBy(2.dp)) {
                        Heading(stringResource(group.title), Modifier)
                        group.note?.let { HeadingNote(stringResource(it), Modifier) }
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
        supportingContent = action.detail?.let { { Text(stringResource(it)) } },
        trailingContent = {
            AnimatedVisibility(action == chosen, enter = fadeIn(motion.fastEffectsSpec()), exit = fadeOut(motion.fastEffectsSpec())) {
                Icon(painterResource(UiR.drawable.ic_sl_check), stringResource(R.string.chosen), tint = MaterialTheme.colorScheme.primary)
            }
        },
        shapes = ListItemDefaults.segmentShapes(choice = true),
        colors = ListItemDefaults.segmentColors(choice = true),
    ) { Text(action.title.text()) }
}
