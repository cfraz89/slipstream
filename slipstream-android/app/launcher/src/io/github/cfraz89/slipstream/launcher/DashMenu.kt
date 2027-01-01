@file:OptIn(ExperimentalSharedTransitionApi::class)

package io.github.cfraz89.slipstream.launcher

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

private val MENU_WIDTH = 400.dp
private val MENU_PADDING = 8.dp
private val MENU_ROW = 76.dp
private val MENU_ICON = 44.dp
/** Concentric with a row's. */
private val MENU_CORNER = MENU_ROW / 2 + MENU_PADDING
/** Of the height, against 1 each above and below. */
private const val MENU_SHARE = 3f

private val travel = BoundsTransform { _, _ -> dashMotion.defaultSpatialSpec() }

/** The same highlight travels from the tab icon to the full row in the central menu. */
@Composable
internal fun rememberPill(scope: SharedTransitionScope, fill: Color, onBar: Boolean): @Composable (Modifier) -> Unit {
    val color by rememberUpdatedState(fill)
    val glowing by rememberUpdatedState(onBar)
    val light by rememberUpdatedState(Palette.accent)
    return remember(scope) {
        movableContentOf { modifier: Modifier ->
            Box(modifier.animateBounds(scope, boundsTransform = travel).drawBehind {
                if (glowing) drawSelection(color, light)
                else drawRoundRect(color, cornerRadius = CornerRadius(size.minDimension / 2))
            })
        }
    }
}

private fun DrawScope.drawSelection(face: Color, accent: Color) {
    val r = size.minDimension / 2
    if (r <= 0f) return
    val glow = Brush.radialGradient(listOf(accent.copy(alpha = 0.55f), Color.Transparent), center, r * 1.6f)
    drawCircle(glow, r * 1.6f)
    drawCircle(face, r * 0.72f)
}

/**
 * What the menus share on the bar and in the middle, drawn in place to keep its order. [current]: they're here.
 * [labelled]: on the bar too.
 */
internal class SharedMenus(
    private val scope: SharedTransitionScope, private val visibility: AnimatedVisibilityScope,
    private val current: Boolean, private val labelled: Boolean, private val pill: @Composable (Modifier) -> Unit, val onPill: Color,
) {
    @Composable
    private fun Modifier.element(key: String) = with(scope) {
        sharedElement(rememberSharedContentState(key), visibility, travel, renderInOverlayDuringTransition = false)
    }

    @Composable
    fun Modifier.icon(menu: Section) = element("icon:$menu")

    @Composable
    fun Modifier.label(menu: Section) = if (labelled) with(scope) {
        sharedBounds(rememberSharedContentState("label:$menu"), visibility, boundsTransform = travel, renderInOverlayDuringTransition = false)
    } else with(visibility) {
        animateEnterExit(fadeIn(dashMotion.defaultEffectsSpec()), fadeOut(dashMotion.fastEffectsSpec()))
    }

    @Composable
    fun Pill(on: Boolean, modifier: Modifier) {
        if (on && current) pill(modifier)
    }

    /** With [corner], and [other] at the other end. */
    @Composable
    fun Backdrop(dock: HomeBars.Dock, corner: Dp, entry: Entry, modifier: Modifier) {
        val rounded by visibility.transition.animateDp({ dashMotion.defaultSpatialSpec() }, "corner") {
            if (it == EnterExitState.Visible) corner else MENU_CORNER - corner
        }
        Box(modifier.element("backdrop").backdrop(dock, { rounded.coerceAtLeast(0.dp) }, entry))
    }
}

/** Shown in the one place it [shows], going there from the last. */
@Composable
internal fun Modifier.sharedIn(scope: SharedTransitionScope, key: String, shows: Boolean) = with(scope) {
    sharedElementWithCallerManagedVisibility(
        rememberSharedContentState(key), shows, boundsTransform = travel, renderInOverlayDuringTransition = false,
    )
}

/** The menus in the middle of the screen, over the [hints]. */
@Composable
internal fun MiddleMenu(
    section: Section, dock: HomeBars.Dock, entry: Entry, menus: SharedMenus, onOutside: () -> Unit, hints: @Composable () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onOutside).padding(horizontal = 16.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(1f))
        Box(Modifier.weight(MENU_SHARE, fill = false).widthIn(max = MENU_WIDTH)) {
            menus.Backdrop(dock, MENU_CORNER, entry, Modifier.matchParentSize())
            Column(Modifier.graphicsLayer { alpha = entry.alpha }.padding(MENU_PADDING)) {
                for (menu in Section.entries) {
                    val on = menu == section
                    // The pill comes from another row under that one's text.
                    MenuRow(menu, on, menus, Modifier.zIndex(if (on) -1f else 0f).weight(1f, fill = false).height(MENU_ROW))
                }
            }
        }
        Column(Modifier.weight(1f), Arrangement.Bottom) { hints() }
    }
}

@Composable
private fun MenuRow(menu: Section, on: Boolean, menus: SharedMenus, modifier: Modifier) = with(menus) {
    val dash = LocalDash.current
    val tint by animateColorAsState(if (on) onPill else Palette.text, dashMotion.fastEffectsSpec(), label = "tint")
    Tappable(on, { dash.touch(menu) }, modifier.fillMaxWidth()) {
        Pill(on, Modifier.matchParentSize())
        Row(
            Modifier.fillMaxSize().padding(horizontal = 28.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically,
        ) {
            MenuIcon(menu, tint, if (on) tint else Palette.accent, Modifier.icon(menu).size(MENU_ICON))
            Text(
                stringResource(menu.title), Modifier.label(menu),
                style = flatText(27.sp, FontWeight.SemiBold, tint), maxLines = 1, softWrap = false,
            )
        }
    }
}

/** A menu, its touches over [content] as they're clipped and it comes from outside. */
@Composable
internal fun Tappable(on: Boolean, onTap: () -> Unit, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.semantics(mergeDescendants = true) { selected = on; role = Role.Tab }) {
        content()
        Box(Modifier.matchParentSize().tappable(CircleShape, onClick = onTap))
    }
}

/** With a [dot] while something waits in it. */
@Composable
internal fun MenuIcon(menu: Section, tint: Color, dot: Color, modifier: Modifier) {
    Box(modifier) {
        Icon(painterResource(menu.icon), null, Modifier.fillMaxSize(), tint = tint)
        if (menu == Section.NOTIFICATIONS && Notifications.groups.isNotEmpty()) {
            Box(Modifier.align(Alignment.TopEnd).fillMaxSize(0.38f).background(dot, CircleShape))
        }
    }
}
