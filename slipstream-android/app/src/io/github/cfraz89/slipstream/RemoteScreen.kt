package io.github.cfraz89.slipstream

import android.content.Context
import androidx.annotation.StringRes
import android.content.res.Configuration
import android.graphics.Rect
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.launcher.hudText
import io.github.cfraz89.slipstream.launcher.tappable
import io.github.cfraz89.slipstream.ui.R as UiR

/** The phone remote's colours, always dark (res/values-night). */
class RemoteTones(context: Context) {
    private val night = context.createConfigurationContext(
        Configuration(context.resources.configuration).apply {
            uiMode = Configuration.UI_MODE_NIGHT_YES or (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv())
        },
    )
    private fun tone(id: Int) = Color(night.getColor(id))
    val surface = tone(R.color.sl_surface)
    val onSurface = tone(R.color.sl_on_surface)
    val onSurfaceVariant = tone(R.color.sl_on_surface_variant)
    val neutral = tone(R.color.sl_surface_container_highest)
    val primaryContainer = tone(R.color.sl_primary_container)
    val onPrimaryContainer = tone(R.color.sl_on_primary_container)
    val tertiary = tone(R.color.sl_tertiary)
    val tertiaryContainer = tone(R.color.sl_tertiary_container)
    val onTertiaryContainer = tone(R.color.sl_on_tertiary_container)
    val primary = tone(R.color.sl_primary)
    val onPrimary = tone(R.color.sl_on_primary)
    val sheet = tone(R.color.sl_surface_container_high)
    private val dark = darkColorScheme()
    val errorContainer = dark.errorContainer
    val onErrorContainer = dark.onErrorContainer
}

/** What the remote's controls show, and what they do; the defaults leave them inert. */
class RemoteScene(
    val context: Context,
    val tones: RemoteTones,
    rows: List<List<RemoteControl>>,
    val layout: RemoteLayout,
    /** What [RemoteControl.NAVBAR] holds. */
    val navbar: List<Navbar.Part>,
    /** What [RemoteControl.SWITCHGEAR] shows; null with none. */
    val switchgear: MappedControls?,
    val press: RemotePress? = null,
    val pressSwitchgear: RemotePress? = null,
) {
    /** The device's buttons, as [mode] has them. */
    data class MappedControls(val controls: Controls, val mode: Mapping)

    val rows = rows.map { row -> row.filter(::has) }.filter { it.isNotEmpty() }

    private fun has(control: RemoteControl) = when (control) {
        RemoteControl.NAVBAR -> navbar.isNotEmpty()
        RemoteControl.SWITCHGEAR -> switchgear != null
        else -> true
    }

    companion object {
        /** [context]'s profile, inert. */
        fun load(context: Context, tones: RemoteTones) = RemoteScene(
            context, tones, RemoteControl.rows(context), RemoteLayout.load(context), navbar(context), switchgear(context),
        )

        /** The device connected, or last connected; null in Android Auto, or with only a touchscreen. */
        fun switchgear(context: Context): MappedControls? {
            if (!SlipstreamMode.isOn(context)) return null
            val address = Mappings.activeAddress(context)
            if (address != null && Mappings.switchgear(context, address) is DeviceSwitchgear.None) return null
            val controls = Mappings.active(context).within(Dash.front)
            return MappedControls(controls, Modes.current(context, controls, Dash.front))
        }

        /** The device's, also while it's off there; empty in Android Auto. */
        fun navbar(context: Context): List<Navbar.Part> =
            if (SlipstreamMode.isOn(context)) Navbar.modules(context).navbarAlone().shown(Navbar.Kind.NAVBAR) else emptyList()
    }
}

/** The remote's rows, or beside an upright navbar where they're too many to stack with it. */
@Composable
fun RemoteControls(scene: RemoteScene, modifier: Modifier, header: @Composable (Modifier) -> Unit) {
    BoxWithConstraints(modifier) {
        val body = Modifier.padding(start = SCREEN_PADDING, end = SCREEN_PADDING, bottom = SCREEN_PADDING)
        if (maxWidth > maxHeight) {
            Column(Modifier.fillMaxSize()) {
                header(Modifier.fillMaxWidth())
                Row(
                    Modifier.weight(1f).fillMaxWidth().then(body),
                    horizontalArrangement = Arrangement.spacedBy(MODULE_GAP),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val (navbar, rows) = scene.rows.partition { RemoteControl.NAVBAR in it }
                    if (navbar.isNotEmpty()) RemoteNavbar(scene, vertical = true)
                    RemoteRows(scene, rows, Modifier.weight(1f).fillMaxHeight())
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                header(Modifier.fillMaxWidth())
                RemoteRows(scene, scene.rows, Modifier.weight(1f).fillMaxWidth().then(body))
            }
        }
    }
}

/** Of ic_sl_app's width. */
const val LOGO_DISC = 100f / 108
/** Of the logo's width. */
private const val DEVICE_GLYPH = 0.54f

/** [icon] on the logo's disc, in place of its waves. */
@Composable
fun DeviceDisc(tones: RemoteTones, icon: DeviceIcon, modifier: Modifier) = Box(modifier, contentAlignment = Alignment.Center) {
    Box(Modifier.fillMaxSize(LOGO_DISC).background(colorResource(UiR.color.sl_icon_background), CircleShape))
    Icon(painterResource(icon.res), null, Modifier.fillMaxSize(DEVICE_GLYPH), tint = tones.onPrimaryContainer)
}

/** The [device], [title], and device, edit profile and disconnect buttons; null taps leave them inert. */
@Composable
fun RemoteHeader(
    tones: RemoteTones,
    title: String,
    modifier: Modifier,
    logo: Modifier = Modifier,
    titled: Modifier = Modifier,
    onEditProfile: (() -> Unit)? = null,
    device: DeviceIcon = DeviceIcon.SCREEN,
    onDevice: (() -> Unit)? = null,
    onDisconnect: (() -> Unit)? = null,
) {
    HudAppBar(
        tones,
        modifier,
        title = {
            Text(
                title,
                style = hudText(20.sp, FontWeight.SemiBold, tones.onSurface),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = titled,
            )
        },
        // The bar insets navigation icons for a 48 dp button's padding, which the disc lacks.
        navigationIcon = { Box(Modifier.padding(start = 12.dp)) { DeviceDisc(tones, device, logo.size(44.dp)) } },
    ) {
        HeaderButton(tones, UiR.drawable.ic_sl_device_settings,stringResource(R.string.device_settings), onDevice)
        HeaderButton(tones, UiR.drawable.ic_sl_profiles, stringResource(R.string.edit_profile), onEditProfile)
        val disconnect = stringResource(R.string.disconnect)
        Tooltipped(disconnect) {
            FilledIconButton(
                onClick = { onDisconnect?.invoke() },
                enabled = onDisconnect != null,
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = tones.errorContainer,
                    contentColor = tones.onErrorContainer,
                ),
            ) {
                Icon(painterResource(UiR.drawable.ic_sl_power), disconnect, Modifier.size(IconButtonDefaults.smallIconSize))
            }
        }
    }
}

/** On the remote's own background, with insets left to the screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HudAppBar(
    tones: RemoteTones,
    modifier: Modifier,
    title: @Composable () -> Unit,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = title,
        modifier = modifier,
        navigationIcon = navigationIcon,
        actions = actions,
        contentPadding = PaddingValues(start = 4.dp, end = pageMargin),
        windowInsets = WindowInsets(0),
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            titleContentColor = tones.onSurface,
            actionIconContentColor = tones.onSurface,
            navigationIconContentColor = tones.onSurface,
        ),
    )
}

@Composable
fun HeaderButton(tones: RemoteTones, icon: Int, description: String, onTap: (() -> Unit)?) {
    Tooltipped(description) {
        Box(
            Modifier.size(48.dp).then(if (onTap == null) Modifier else Modifier.tappable(CircleShape, onClick = onTap)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), description, tint = tones.onSurface, modifier = Modifier.size(24.dp))
        }
    }
}

/** [rows], spare height split evenly between them; a row's tiles share its width. */
@Composable
private fun RemoteRows(scene: RemoteScene, rows: List<List<RemoteControl>>, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = EvenGaps(MODULE_GAP)) {
        for (row in rows) {
            // The pads shrink to the height that's left.
            val flexible = RemoteControl.REMOTE in row || RemoteControl.SWITCHGEAR in row
            Row(
                (if (flexible) Modifier.weight(1f, fill = false) else Modifier).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MODULE_GAP),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (control in row) {
                    BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) { Tile(scene, control, maxWidth) }
                }
            }
        }
    }
}

/** The device's navbar, filling the width, or the height when [vertical]. */
@Composable
private fun RemoteNavbar(scene: RemoteScene, vertical: Boolean) {
    val live = scene.press != null
    val profile = Profiles.currentId(scene.context)
    val bars = remember(scene.context, profile, live) { BarWindow.Shown(scene.context, BarWindow.Place.Phone(live)) }
    DisposableEffect(bars) { onDispose { bars.close() } }
    BoxWithConstraints(
        (if (vertical) Modifier.fillMaxHeight().width(NAVBAR) else Modifier.fillMaxWidth().height(NAVBAR))
            .clip(RoundedCornerShape(Navbar.corner(NAVBAR.value.toInt()).dp))
            .background(scene.tones.neutral),
    ) {
        val padding = with(LocalDensity.current) { NAVBAR_PADDING.roundToPx() }
        bars.Panel(Navbar.Bar(Rect(0, 0, constraints.maxWidth, constraints.maxHeight), vertical, padding), collapsed = false)
    }
}

/** Scaled down to [width] where its full size doesn't fit. */
@Composable
private fun Tile(scene: RemoteScene, control: RemoteControl, width: Dp) {
    val tones = scene.tones
    when (control) {
        RemoteControl.NAVBAR -> RemoteNavbar(scene, vertical = false)
        RemoteControl.MEDIA -> {
            val scale = minOf(1f, width / MEDIA_WIDTH)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp * scale), verticalAlignment = Alignment.CenterVertically) {
                KeyButton(scene, KeyEvent.KEYCODE_MEDIA_PREVIOUS, R.drawable.ic_sl_skip_previous, R.string.playing_previous, 64.dp * scale)
                KeyButton(
                    scene, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, R.drawable.ic_sl_play_pause, R.string.action_play_pause, 80.dp * scale,
                    tones.primaryContainer, tones.onPrimaryContainer,
                )
                KeyButton(scene, KeyEvent.KEYCODE_MEDIA_NEXT, R.drawable.ic_sl_skip_next, R.string.playing_next, 64.dp * scale)
            }
        }
        RemoteControl.REMOTE -> RemoteTile(scene, width)
        RemoteControl.SWITCHGEAR -> scene.switchgear?.let { RemoteSwitchgear(scene.context, it.controls,it.mode, tones, scene.pressSwitchgear) }
    }
}

/** Filling [width], unless the height there is runs out first. */
@Composable
private fun RemoteTile(scene: RemoteScene, width: Dp) {
    val grid = scene.layout
    if (grid.rows == 0) return
    val tones = scene.tones
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val wide = width / grid.columns
        val cell = if (constraints.hasBoundedHeight) minOf(wide, maxHeight / grid.rows) else wide
        RemoteGrid(grid, cell, RemoteColours(tones.neutral, tones.onSurface, tones.primaryContainer, tones.onPrimaryContainer), scene.press)
    }
}

/** Held while the finger is down, so long presses work. */
@Composable
private fun KeyButton(
    scene: RemoteScene,
    code: Int,
    icon: Int,
    @StringRes title: Int,
    size: Dp,
    fill: Color = scene.tones.neutral,
    tint: Color = scene.tones.onSurface,
) {
    val description = stringResource(title)
    val view = LocalView.current
    var pressed by remember { mutableStateOf(false) }
    val press = scene.press
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(fill)
            .background(if (pressed) scene.tones.onSurface.copy(alpha = 0.16f) else Color.Transparent)
            .semantics {
                role = Role.Button
                contentDescription = description
                onClick {
                    press?.invoke(code, true)
                    press?.invoke(code, false)
                    true
                }
            }
            .pointerInput(code, press) {
                if (press == null) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown().consume()
                    pressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    press(code, true)
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                        press(code, false)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(size * 0.44f))
    }
}

/** Spare height split evenly around and between the items, the gaps between at least [min]. */
internal class EvenGaps(private val min: Dp) : Arrangement.Vertical {
    override val spacing = min

    override fun Density.arrange(totalSize: Int, sizes: IntArray, outPositions: IntArray) {
        if (sizes.isEmpty()) return
        val spare = totalSize - sizes.sum()
        val between = sizes.size - 1
        val gap = maxOf(min.roundToPx(), spare / (between + 2))
        var y = maxOf(0, (spare - gap * between) / 2)
        sizes.forEachIndexed { i, size ->
            outPositions[i] = y
            y += size + gap
        }
    }
}

val MODULE_GAP = 32.dp
/** Across the navbar, and either side of what's in it. */
private val NAVBAR = 56.dp
private val NAVBAR_PADDING = 2.dp

/** Around everything below the app bar. */
val SCREEN_PADDING = 24.dp
/** The media keys at full size: two 64 dp, one 80 dp, two 20 dp gaps. */
private val MEDIA_WIDTH = 248.dp
