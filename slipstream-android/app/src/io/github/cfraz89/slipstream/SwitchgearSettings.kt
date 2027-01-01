@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val motion: MotionScheme
    @Composable get() = MaterialTheme.motionScheme
private val PAD_HEIGHT = 240.dp
private val TYPE_ICON = 40.dp
private val ADD_ICON = 18.dp
/** Of a group's actions, from its title. */
private val GROUP_INSET = 16.dp
/** How far a pad's middle button stands out from the rest. */
private const val MIDDLE = 0.16f
/** How long a press on the device lights its button. */
private const val LIT_MS = 500L
/** More don't fit side by side. */
private const val STYLES_BESIDE = 3

private val Gesture.title get() = when (this) {
    Gesture.PRESS -> R.string.press
    Gesture.TWICE -> R.string.double_press
    Gesture.HOLD -> R.string.hold
}

/** What [address]'s buttons do in the app [picked], or by default for null. */
@Composable
fun SwitchgearSettings(
    context: Context, address: String, picked: String?, onPick: (String?) -> Unit, onPress: (String?, ButtonPress) -> Unit,
) {
    val prefs = Profiles.global(context)
    val switchgear by remember(address) { PrefState(prefs) { Mappings.switchgear(context, address) } }
    val types by remember(address) { PrefState(prefs) { Mappings.types(context, address) } }
    var choosing by remember { mutableStateOf(false) }
    val at = switchgear
    if (choosing || at is DeviceSwitchgear.Unsure) {
        TypeChoice(types, (at as? DeviceSwitchgear.Known)?.type) { chosen ->
            Mappings.chooseType(context, address, chosen)
            Dash.readControls(context)
            choosing = false
        }
        return
    }
    when (at) {
        is DeviceSwitchgear.Known -> if (types.size > 1) PadRow(at.type) { choosing = true }
        is DeviceSwitchgear.None -> StatusRow(R.string.touchscreen_only, null)
        else -> StatusRow(R.string.switchgear_unknown, R.string.switchgear_unknown_detail)
    }
    if (at !is DeviceSwitchgear.None) Places(context, address, picked, onPick, onPress)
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

@Composable
private fun PadRow(type: SwitchgearType, onChange: () -> Unit) = SegmentedList(Modifier.padding(bottom = 16.dp)) {
    ListItem(
        onClick = onChange,
        leadingContent = {
            PadPicture(type.illustration, type.layout.pad.keys, emptySet(), padColors(), Modifier.size(TYPE_ICON), marked = false)
        },
        trailingContent = { ValueText(stringResource(type.name)) },
        shapes = ListItemDefaults.segmentShapes(),
        colors = ListItemDefaults.segmentColors(),
    ) { Text(stringResource(R.string.switchgear_pad)) }
}

@Composable
private fun StatusRow(@StringRes title: Int, @StringRes detail: Int?) = SegmentedList(Modifier.padding(bottom = 16.dp)) {
    ListItem(
        leadingContent = { GlyphBadge(UiR.drawable.ic_sl_info) },
        supportingContent = detail?.let { { Text(stringResource(it)) } },
        shapes = ListItemDefaults.segmentShapes(),
        colors = ListItemDefaults.segmentColors(),
    ) { Text(stringResource(title)) }
}

@Composable
private fun ValueText(value: String, color: Color = Color.Unspecified) = Text(value, color = color, style = MaterialTheme.typography.bodyMedium)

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
private fun Places(
    context: Context, address: String, picked: String?, onPick: (String?) -> Unit, onPress: (String?, ButtonPress) -> Unit,
) {
    val prefs = Profiles.global(context)
    val apps by remember(address) { PrefState(prefs) { Mappings.apps(context, address) } }
    val app = picked?.takeIf { it in apps }
    val controls by remember(address) { PrefState(prefs) { Mappings.controls(context, address) } }
    val used by remember(address, app) { PrefState(prefs) { Mappings.used(context, address, Mappings.controls(context, address), app) } }
    val own = controls.own(app)
    fun edit(change: () -> Unit) {
        change()
        Dash.readControls(context)
    }
    PlacePicker(context, apps, app, onPick) { added ->
        if (added !in apps) edit { Mappings.use(context, address, added, controls.default.id) }
        onPick(added)
    }
    var opened by rememberSaveable { mutableStateOf<Input?>(null) }
    SegmentedList(Modifier.padding(top = 8.dp)) { ButtonsMap(controls, used) { opened = it } }
    opened?.let { input -> ButtonSheet(controls, used, placeName(context, app), input, { opened = null }) { onPress(app, it) } }
    StyleChoice(controls.within(app), used) { edit { Mappings.use(context, address, app, it.id) } }
    val named = (used as? Mapping.Custom)?.takeIf { it.place == null }
    if (app != null || named != null || own != null) SegmentedList(Modifier.padding(top = 24.dp)) {
        if (own != null) {
            val ask = Confirm(stringResource(R.string.custom_remove_ask), null, R.string.remove)
            RemoveRow(stringResource(R.string.custom_remove), ask) { edit { Mappings.delete(context, own) } }
        }
        if (named != null) {
            val ask = Confirm(stringResource(R.string.delete_ask, named.name), stringResource(R.string.mapping_delete_detail), R.string.delete)
            RemoveRow(stringResource(R.string.mapping_delete, named.name), ask) { edit { Mappings.delete(context, named) } }
        }
        if (app != null) {
            val label = Taskbar.label(context, app)
            val ask = own?.let { Confirm(stringResource(R.string.mapping_remove_ask, label), null, R.string.remove) }
            RemoveRow(stringResource(R.string.mapping_remove, label), ask) { edit { Mappings.remove(context, address, app) } }
        }
    }
}

/** The default, each of [apps], and adding another. */
@Composable
fun PlacePicker(context: Context, apps: Set<String>, app: String?, onPick: (String?) -> Unit, onAdd: (String) -> Unit) {
    val add = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringExtra(AppPickerActivity.EXTRA_PACKAGE)?.let(onAdd)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (place in listOf(null) + apps.sortedBy { Taskbar.label(context, it).lowercase() }) {
            ToggleButton(place == app, { onPick(place) }, Modifier.semantics { role = Role.RadioButton }) { Text(placeName(context, place)) }
        }
        FilledTonalButton({ add.launch(Intent(context, AppPickerActivity::class.java)) }) {
            Icon(painterResource(UiR.drawable.ic_sl_add), null, Modifier.padding(end = 8.dp).size(ADD_ICON))
            Text(stringResource(R.string.add_app))
        }
    }
}

@Composable
private fun placeName(context: Context, app: String?) = app?.let { Taskbar.label(context, it) } ?: stringResource(R.string.mapping_default)

/** The mappings [controls] has. */
@Composable
private fun StyleChoice(controls: Controls, used: Mapping, onPick: (Mapping) -> Unit) {
    val styles = controls.listed
    if (styles.size == 1) return
    val titles = styles.associate { it.id to controls.title(it).text() }
    Heading(stringResource(R.string.mapping_style), Modifier.padding(top = 24.dp, bottom = 8.dp))
    if (styles.size <= STYLES_BESIDE) {
        ConnectedChoice(styles.map { it.id }, used.id, { id -> onPick(styles.first { it.id == id }) }, Modifier.fillMaxWidth(), fill = true) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                StyleIcon(controls.icon(styles.first { style -> style.id == it }))
                Text(titles.getValue(it), maxLines = 1)
            }
        }
    } else SegmentedList {
        for (style in styles) Choice(titles.getValue(style.id), null, style.id == used.id, controls.icon(style)) { onPick(style) }
    }
}

@Composable
private fun StyleIcon(@DrawableRes icon: Int) = Icon(painterResource(icon), null, Modifier.size(24.dp))

class Confirm(val title: String, val detail: String?, @param:StringRes val action: Int)

@Composable
private fun ConfirmDialog(ask: Confirm,onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(ask.title) },
    text = ask.detail?.let { { Text(it) } },
    confirmButton = {
        TextButton({
            onDismiss()
            onConfirm()
        }) { Text(stringResource(ask.action)) }
    },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)

/** At once, with nothing to [ask]. */
@Composable
fun RemoveRow(title: String, ask: Confirm?, onRemove: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    ListItem(
        onClick = { if (ask == null) onRemove() else asking = true },
        leadingContent = { Icon(painterResource(UiR.drawable.ic_sl_delete), null, tint = MaterialTheme.colorScheme.error) },
        shapes = ListItemDefaults.segmentShapes(),
        colors = ListItemDefaults.segmentColors(),
    ) { Text(title, color = MaterialTheme.colorScheme.error) }
    if (asking && ask != null) ConfirmDialog(ask, { asking = false }, onRemove)
}

/** The device's buttons drawn on a segment, with what each does in [mapping]. */
@Composable
private fun ButtonsMap(controls: Controls, mapping: Mapping, onPick: (Input) -> Unit) {
    val layout = controls.layout
    val lit = litInput()
    val touch = ButtonTouch.Pick(onPick)
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val look = CalloutLook(
        padColors(), colors.outline, colors.inverseOnSurface, colors.primary,
        type.labelLarge.copy(color = colors.onSurface), type.labelMedium.copy(color = colors.onSurfaceVariant),
    )
    Column(Modifier.segment().padding(16.dp), Arrangement.spacedBy(8.dp)) {
        val title = @Composable { Text(stringResource(R.string.mapping_tap_to_change), style = type.labelMedium, color = colors.onSurfaceVariant) }
        if (layout.pad.isEmpty()) {
            title()
        } else {
            PadCallouts(
                controls.type.illustration, controls.labels(mapping), layout.pad.filterValues { it == lit }.keys, look,
                Modifier.fillMaxWidth().height(PAD_HEIGHT), touch = touch.named(layout.pad::getValue), title = title,
            )
        }
        KeyCallouts(sideKeys(controls, mapping, setOfNotNull(lit), touch), look)
    }
}

/** The buttons off the pad. */
fun sideKeys(controls: Controls, mapping: Mapping, lit: Set<Input>, touch: ButtonTouch<Input>?) = controls.layout.beside.map { input ->
    SideKey(input.title, input.mark, controls.label(mapping, input), input in lit, touch?.named { input })
}

/** Each way to press [input] and what it does in [used], [place]'s mapping. */
@Composable
private fun ButtonSheet(controls: Controls, used: Mapping, place: String, input: Input, onDismiss: () -> Unit, onPress: (ButtonPress) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val type = controls.type
    ModalBottomSheet(onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                Text(stringResource(type.title(input)), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Text(place, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            SegmentedList {
                for (press in type.gestures(input).map { ButtonPress(input, it) }) {
                    val action = used.action(press)
                    val opens = action == Action.DASH
                    ListItem(
                        onClick = {
                            scope.launch { sheet.hide() }.invokeOnCompletion {
                                onDismiss()
                                onPress(press)
                            }
                        },
                        // A Home button's press can't change.
                        enabled = !opens || press in type.dashChoices,
                        trailingContent = {
                            if (opens) ValueText(stringResource(R.string.open_dash), MaterialTheme.colorScheme.primary)
                            else ValueText(action.title.text())
                        },
                        shapes = ListItemDefaults.segmentShapes(),
                        colors = ListItemDefaults.segmentColors(),
                    ) { Text(stringResource(press.gesture.title)) }
                }
            }
            if (controls.dashPresses.any { it.input == input }) {
                HeadingNote(stringResource(R.string.open_dash_note), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
            }
        }
    }
}
/** What [press] does in [app], or by default for null. Choosing goes back. */
@Composable
fun PressScreen(context: Context, address: String, app: String?, press: ButtonPress, onBack: () -> Unit) {
    val controls = remember { Mappings.controls(context, address) }
    val used = remember { Mappings.used(context, address, controls, app) }
    val own = controls.own(app)
    val chosen = used.action(press)
    var replacing by remember { mutableStateOf<Action?>(null) }
    fun change(action: Action) {
        if (action == Action.DASH) Mappings.setDashPress(context, address, press) else Mappings.change(context, address, app, press, action)
        Dash.readControls(context)
        onBack()
    }
    fun choose(action: Action) = when {
        action == chosen -> onBack()
        action != Action.DASH && own != null && own.id != used.id -> replacing = action
        else -> change(action)
    }
    val subtitle = "${stringResource(controls.type.title(press.input))} · ${placeName(context, app)}"
    Page({ TopBar(stringResource(press.gesture.title), onBack, subtitle = subtitle) }) {
        SegmentedList {
            if (press in controls.type.dashChoices) {
                val detail = stringResource(if (chosen == Action.DASH) R.string.open_dash_move else R.string.open_dash_same)
                Choice(stringResource(R.string.open_dash), detail, chosen == Action.DASH) { choose(Action.DASH) }
            }
            if (chosen != Action.DASH) ActionChoice(Action.NONE, chosen, ::choose)
        }
        if (chosen != Action.DASH) SegmentedList(Modifier.padding(top = 24.dp)) {
            for (group in ActionGroup.entries) key(group) { ActionGroupRow(group, chosen, ::choose) }
        }
    }
    replacing?.let { action ->
        val detail = stringResource(R.string.mapping_replace_detail, used.title.text())
        ConfirmDialog(Confirm(stringResource(R.string.mapping_replace_ask), detail, R.string.replace), { replacing = null }) { change(action) }
    }
}

/** [group]'s actions, shown once it's pressed; until then, the one [chosen]. */
@Composable
private fun ActionGroupRow(group: ActionGroup, chosen: Action, onChoose: (Action) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, motion.fastSpatialSpec(), label = "turn")
    val current = chosen.takeIf { it.group == group && !open }
    val detail = current?.title?.text() ?: group.note?.let { stringResource(it) }
    fun toggle(): Boolean {
        open = !open
        return true
    }
    Column {
        ListItem(
            onClick = { toggle() },
            modifier = Modifier.semantics { if (open) collapse { toggle() } else expand { toggle() } },
            supportingContent = detail?.let { { Text(it, color = if (current != null) MaterialTheme.colorScheme.primary else Color.Unspecified) } },
            trailingContent = { Icon(painterResource(UiR.drawable.ic_sl_expand), null, Modifier.graphicsLayer { rotationZ = turn }) },
            shapes = ListItemDefaults.segmentShapes(),
            colors = ListItemDefaults.segmentColors(),
        ) { Text(stringResource(group.title)) }
        AnimatedVisibility(
            open,
            enter = expandVertically(motion.defaultSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
            exit = shrinkVertically(motion.defaultSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
        ) {
            Column(Modifier.padding(top = ListItemDefaults.SegmentedGap), Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                for (action in Action.entries) if (action.group == group) ActionChoice(action, chosen, onChoose, GROUP_INSET)
            }
        }
    }
}

@Composable
private fun ActionChoice(action: Action, chosen: Action, onChoose: (Action) -> Unit, inset: Dp = 0.dp) =
    Choice(action.title.text(), action.detail?.let { stringResource(it) }, action == chosen, inset = inset) { onChoose(action) }

/** One of several in a [SegmentedList]. */
@Composable
private fun Choice(
    title: String, detail: String?, chosen: Boolean, @DrawableRes icon: Int? = null, inset: Dp = 0.dp, onChoose: () -> Unit,
) {
    ListItem(
        selected = chosen,
        onClick = onChoose,
        leadingContent = icon?.let { { StyleIcon(it) } },
        supportingContent = detail?.let { { Text(it) } },
        trailingContent = {
            AnimatedVisibility(chosen, enter = fadeIn(motion.fastEffectsSpec()), exit = fadeOut(motion.fastEffectsSpec())) {
                Icon(painterResource(UiR.drawable.ic_sl_check), stringResource(R.string.chosen), tint = MaterialTheme.colorScheme.primary)
            }
        },
        shapes = ListItemDefaults.segmentShapes(choice = true),
        colors = ListItemDefaults.segmentColors(choice = true),
        contentPadding = ListItemDefaults.ContentPadding + PaddingValues(start = inset),
    ) { Text(title) }
}
