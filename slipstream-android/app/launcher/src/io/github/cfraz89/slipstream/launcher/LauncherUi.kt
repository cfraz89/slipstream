package io.github.cfraz89.slipstream.launcher

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import io.github.cfraz89.slipstream.focusIndicator
import io.github.cfraz89.slipstream.ui.R as UiR
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em

/** Rajdhani, OFL. */
val Hud = FontFamily(
    Font(R.font.hud_light, FontWeight.Light),
    Font(R.font.hud_medium, FontWeight.Medium),
    Font(R.font.hud_semibold, FontWeight.SemiBold),
)

/** Of the [LauncherTheme]. */
val LocalDark = staticCompositionLocalOf { true }

/** From res/values/colors.xml and res/color, for [LocalDark]. */
object Palette {
    val background @Composable get() = pick(R.color.background, R.color.background_light)
    val text @Composable get() = pick(R.color.text_primary, R.color.text_primary_light)
    val textSecondary @Composable get() = pick(R.color.text_secondary, R.color.text_secondary_light)
    val accent @Composable get() = pick(R.color.accent, R.color.accent_light)
    val tab @Composable get() = pick(UiR.color.sl_icon_wave, UiR.color.sl_icon_background)
    val onAccent @Composable get() = pick(R.color.on_accent, R.color.on_accent_light)
    val tonal @Composable get() = pick(R.color.tonal, R.color.tonal_light)
    val onTonal @Composable get() = pick(R.color.on_tonal, R.color.on_tonal_light)
    val card @Composable get() = pick(R.color.slot, R.color.slot_light)
    val pad @Composable get() = pick(R.color.background, R.color.tonal_light)
    val padMiddle @Composable get() = pick(R.color.tonal, R.color.slot_light)
    val ripple @Composable get() = pick(R.color.ripple, R.color.ripple_light)

    @Composable
    private fun pick(dark: Int, light: Int) = colorResource(if (LocalDark.current) dark else light)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LauncherTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = CompositionLocalProvider(LocalDark provides dark) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val themedContext = remember(context, configuration, dark) {
        val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        context.createConfigurationContext(Configuration(configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        })
    }
    MaterialExpressiveTheme(
        colorScheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = Palette.accent,
            onPrimary = Palette.onAccent,
            primaryContainer = Color(themedContext.getColor(UiR.color.sl_primary_container)),
            onPrimaryContainer = Color(themedContext.getColor(UiR.color.sl_on_primary_container)),
            surfaceContainerHigh = Color(themedContext.getColor(UiR.color.sl_surface_container_high)),
            secondaryContainer = Palette.tonal,
            onSecondaryContainer = Palette.onTonal,
            tertiary = Color(themedContext.getColor(UiR.color.sl_tertiary)),
            onTertiary = Color(themedContext.getColor(UiR.color.sl_on_tertiary)),
            tertiaryContainer = Color(themedContext.getColor(UiR.color.sl_tertiary_container)),
            onTertiaryContainer = Color(themedContext.getColor(UiR.color.sl_on_tertiary_container)),
            background = Palette.background,
            surface = Palette.background,
            onBackground = Palette.text,
            onSurface = Palette.text,
            onSurfaceVariant = Palette.textSecondary,
        ),
        content = content,
    )
}

/** Shadowed, or haloed when dark, to stay legible on any wallpaper. */
@Composable
fun hudText(size: TextUnit, weight: FontWeight = FontWeight.Medium, color: Color = Palette.text) =
    TextStyle(
        fontFamily = Hud,
        fontWeight = weight,
        fontSize = size,
        color = color,
        shadow = if (LocalDark.current) Shadow(Color(0x99000000), Offset(0f, 1f), 6f) else Shadow(Color(0x99ffffff), blurRadius = 6f),
    )

@Composable
fun hudCaption(scale: Float = 1f): TextStyle =
    hudText(sp(R.dimen.status_detail_size) * scale, color = Palette.textSecondary)
        .copy(letterSpacing = 0.12.em)

@Composable
fun sp(id: Int): TextUnit = with(LocalDensity.current) { dimensionResource(id).toSp() }

/** The dash's button: the logo in silver, with a glow round its rim. */
@Composable
fun DashIcon(modifier: Modifier = Modifier) {
    val disc = colorResource(UiR.color.sl_icon_background)
    val glow = colorResource(UiR.color.sl_icon_wave)
    Icon(
        painterResource(UiR.drawable.ic_sl_dash), null,
        modifier.drawBehind {
            drawCircle(Brush.radialGradient(RIM to glow, (1 + RIM) / 2 to glow.copy(alpha = 0.3f), 1f to glow.copy(alpha = 0f)))
            drawCircle(disc, size.minDimension / 2 * RIM)
        },
        tint = colorResource(UiR.color.sl_icon_middle_wave),
    )
}

/** The disc's share of the icon; the glow has the rest. */
private const val RIM = 0.8f

/**
 * Shrinks on press, so feedback shows despite stream lag, and draws an accent ring when focused;
 * the ripple's focus tint is too faint on a wallpaper.
 */
fun Modifier.tappable(shape: Shape, onLongClick: (() -> Unit)? = null, onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.94f else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "press",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
        .focusIndicator(focused, Palette.accent, shape)
        .clip(shape)
        .combinedClickable(interaction, ripple(color = Palette.ripple), onLongClick = onLongClick, onClick = onClick)
}

