package io.github.cfraz89.slipstream.launcher

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.DrawableImage
import io.github.cfraz89.slipstream.Loadable
import io.github.cfraz89.slipstream.Loaded
import io.github.cfraz89.slipstream.PadPlace
import io.github.cfraz89.slipstream.PadRing
import io.github.cfraz89.slipstream.ui.R as UiR

internal val overlayMotion = MotionScheme.expressive()

private val MARGIN = 16.dp
private val ROW_MIN = 56.dp
private val ROW_MAX = 88.dp
private val RAIL_WIDE = 300.dp
private val RAIL_INSIDE = 232.dp
/** Narrower, the rail goes down to its icons inside a section. */
private val NARROW = 620.dp

/** Unshadowed: the overlay is shaded already. */
@Composable
private fun flatText(size: TextUnit, weight: FontWeight = FontWeight.Medium, color: Color = Palette.text) =
    hudText(size, weight, color).copy(shadow = null)

/** The highlight's fill and content. */
private data class Highlight(val fill: Color, val content: Color)

/** The sections and the highlighted one's items; [entry] runs from 0 to 1 as it opens. */
@Composable
internal fun OverlayPanel(insets: PaddingValues, entry: () -> Float) {
    // Kept as it was while it closes.
    var place by remember { mutableStateOf(HomeOverlay.place ?: OverlayState.Open().place) }
    HomeOverlay.place?.let { place = it }
    val inside = place !is Place.OnSection
    Box(
        Modifier.fillMaxSize()
            .clickable(remember { MutableInteractionSource() }, null) { if (HomeOverlay.covered) HomeOverlay.close() }
            .padding(insets).padding(MARGIN),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val narrow = maxWidth < NARROW
            val row = ((maxHeight - MARGIN) / (Section.entries.size + 1)).coerceIn(ROW_MIN, ROW_MAX)
            val rail by animateDpAsState(
                when {
                    !inside -> minOf(RAIL_WIDE, maxWidth * 0.5f)
                    narrow -> row
                    else -> RAIL_INSIDE
                },
                overlayMotion.defaultSpatialSpec(), label = "rail",
            )
            Column {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(MARGIN)) {
                    Column(
                        Modifier.width(rail.coerceAtLeast(row)).fillMaxHeight().graphicsLayer {
                            alpha = entry().coerceIn(0f, 1f)
                            translationX = (entry() - 1f) * 64.dp.toPx()
                        },
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Rail(place, row, labels = !(narrow && inside))
                        PreviousApp(!inside, row)
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().graphicsLayer {
                            alpha = entry().coerceIn(0f, 1f)
                            translationX = (1f - entry()) * 96.dp.toPx()
                        },
                    ) {
                        Items(place, inside, row, Modifier.weight(1f))
                        if (!narrow) GuideCard()
                    }
                }
                if (narrow) GuideCard()
            }
        }
    }
}

/** The sections, one highlight sliding between them. */
@Composable
private fun Rail(place: Place, row: Dp, labels: Boolean) {
    val on = place is Place.OnSection
    val at by animateFloatAsState(place.section.ordinal.toFloat(), overlayMotion.defaultSpatialSpec(), label = "section")
    val fill by animateColorAsState(if (on) Palette.accent else Palette.tonal, overlayMotion.defaultEffectsSpec(), label = "fill")
    val content by animateColorAsState(if (on) Palette.onAccent else Palette.onTonal, overlayMotion.defaultEffectsSpec(), label = "content")
    val corner by animateDpAsState(if (on) row / 2 else row / 4, overlayMotion.fastSpatialSpec(), label = "corner")
    val gap = 3.dp
    Box {
        Box(
            Modifier.offset(y = row * at).fillMaxWidth().height(row).padding(vertical = gap)
                .clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).background(fill),
        )
        Column {
            for (section in Section.entries) {
                val chosen = section == place.section
                val tint by animateColorAsState(if (chosen) content else Palette.text, overlayMotion.fastEffectsSpec(), label = "tint")
                val scale by animateFloatAsState(if (chosen) 1.15f else 1f, overlayMotion.fastSpatialSpec(), label = "icon")
                Row(
                    Modifier.fillMaxWidth().height(row).padding(vertical = gap)
                        .semantics { selected = chosen }
                        .tappable(RoundedCornerShape(row / 2)) { HomeOverlay.touch(section) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(row), contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(section.icon), stringResource(section.title),
                            Modifier.size(row * 0.42f).graphicsLayer { scaleX = scale; scaleY = scale }, tint = tint,
                        )
                    }
                    AnimatedVisibility(
                        labels,
                        enter = fadeIn(overlayMotion.defaultEffectsSpec()) + expandHorizontally(overlayMotion.defaultSpatialSpec()),
                        exit = fadeOut(overlayMotion.fastEffectsSpec()) + shrinkHorizontally(overlayMotion.fastSpatialSpec()),
                    ) {
                        Text(
                            stringResource(section.title), style = flatText((row.value * 0.34f).sp, FontWeight.SemiBold, tint),
                            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** What the middle button opens from the sections. */
@Composable
private fun PreviousApp(on: Boolean, row: Dp) {
    val app = HomeOverlay.previous
    AnimatedVisibility(
        on && app != null,
        enter = fadeIn(overlayMotion.defaultEffectsSpec()) + scaleIn(overlayMotion.defaultSpatialSpec(), 0.8f, TransformOrigin(0f, 0.5f)),
        exit = fadeOut(overlayMotion.fastEffectsSpec()) + scaleOut(overlayMotion.fastSpatialSpec(), 0.8f, TransformOrigin(0f, 0.5f)),
    ) {
        AnimatedContent(app, label = "previous") { shown ->
            if (shown == null) return@AnimatedContent
            Row(
                Modifier.fillMaxWidth().height(row).tappable(RoundedCornerShape(row / 2)) { HomeOverlay.press(OverlayKey.MIDDLE) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(row), contentAlignment = Alignment.Center) {
                    val places = HomeOverlay.guidePad.places
                    if (PadPlace.MIDDLE in places) {
                        PadRing(places, setOf(PadPlace.MIDDLE), Palette.textSecondary, Palette.accent, Palette.onAccent, Modifier.size(row * 0.5f))
                    }
                }
                DrawableImage(shown.icon, Modifier.size(row * 0.46f))
                Spacer(Modifier.width(10.dp))
                Text(
                    shown.label, style = flatText((row.value * 0.27f).sp, color = Palette.textSecondary),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun Items(place: Place, inside: Boolean, row: Dp, modifier: Modifier) {
    val focus by animateFloatAsState(if (inside) 1f else 0f, overlayMotion.defaultSpatialSpec(), label = "inside")
    AnimatedContent(
        place.section,
        modifier.graphicsLayer {
            val f = 0.96f + 0.04f * focus
            scaleX = f
            scaleY = f
            alpha = (0.7f + 0.3f * focus).coerceIn(0f, 1f)
            transformOrigin = TransformOrigin(0f, 0.5f)
        },
        transitionSpec = {
            // Wrapping round carries on the same way.
            val last = Section.entries.lastIndex
            val step = targetState.ordinal - initialState.ordinal
            val down = if (step == last || step == -last) step < 0 else step > 0
            val way = if (down) 1 else -1
            (slideInVertically(overlayMotion.defaultSpatialSpec()) { way * it / 3 } + fadeIn(overlayMotion.defaultEffectsSpec())) togetherWith
                (slideOutVertically(overlayMotion.defaultSpatialSpec()) { -way * it / 3 } + fadeOut(overlayMotion.fastEffectsSpec()))
        },
        label = "items",
    ) { section ->
        val shown = if (place.section == section) place else Place.OnSection(section)
        val apps = HomeOverlay.allApps
        if (section == Section.ALL_APPS && apps !is Loadable.Loaded) {
            Loaded(apps, Modifier.fillMaxSize(), color = Palette.accent) {}
        } else {
            SectionItems(section, shown, row)
        }
    }
}

@Composable
private fun SectionItems(section: Section, place: Place, row: Dp) {
    val items by remember(section) { derivedStateOf { HomeOverlay.items(section) } }
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(start = MARGIN), contentAlignment = Alignment.CenterStart) {
            val empty = when (section) {
                Section.APPS -> R.string.no_apps
                Section.MEDIA -> R.string.no_media
                Section.NOTIFICATIONS -> R.string.no_notifications
                Section.ASSISTANT -> R.string.start_assistant
                Section.ALL_APPS -> R.string.no_apps
            }
            Text(stringResource(empty), style = flatText((row.value * 0.27f).sp, color = Palette.textSecondary))
        }
        return
    }
    val letters by remember(section) { derivedStateOf { if (section == Section.ALL_APPS) HomeOverlay.letters() else emptyList() } }
    val letterAt = remember(letters) { letters.associate { (letter, keys) -> keys.first() to letter } }
    val group = (place as? Place.OnLetter)?.let { on -> letters.firstOrNull { it.first == on.letter }?.second }.orEmpty()
    val chosen = when (place) {
        is Place.OnItem -> items.indexOfFirst { it.key.name == place.key }.takeIf { it >= 0 } ?: place.index.coerceIn(items.indices)
        is Place.OnLetter -> items.indexOfFirst { it.key.name == group.firstOrNull() }
        is Place.OnSection -> -1
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val list = rememberLazyListState()
        val centre = with(LocalDensity.current) { ((maxHeight - row) / 2).roundToPx() }
        LaunchedEffect(chosen) { list.animateScrollToItem(chosen.coerceAtLeast(0), -centre) }
        LazyColumn(
            Modifier.fillMaxSize(), list,
            // Few enough to fit, they sit level with the sections.
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            itemsIndexed(items, key = { _, item -> item.key.name }) { index, item ->
                Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
                    if (letters.isNotEmpty()) {
                        val letter = letterAt[item.key.name]
                        Letter(letter, letter != null && (place as? Place.OnLetter)?.letter == letter, row * 0.7f)
                    }
                    ItemRow(item, index == chosen && place is Place.OnItem, item.key.name in group, row) {
                        HomeOverlay.touch(section, item)
                    }
                }
            }
        }
    }
}

@Composable
private fun Letter(letter: String?, on: Boolean, size: Dp) {
    val fill by animateFloatAsState(if (on) 1f else 0f, overlayMotion.fastSpatialSpec(), label = "letter")
    val tint by animateColorAsState(if (on) Palette.onAccent else Palette.textSecondary, overlayMotion.fastEffectsSpec(), label = "letter tint")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = fill; scaleY = fill }.background(Palette.accent, CircleShape))
        if (letter != null) Text(letter, style = flatText((size.value * 0.5f).sp, FontWeight.SemiBold, tint))
    }
    Spacer(Modifier.width(8.dp))
}

/** [grouped]: under the highlighted letter. */
@Composable
private fun ItemRow(item: OverlayItem, on: Boolean, grouped: Boolean, row: Dp, onClick: () -> Unit) {
    val look = when {
        on -> Highlight(Palette.accent, Palette.onAccent)
        grouped -> Highlight(Palette.tonal, Palette.onTonal)
        else -> Highlight(Palette.card, Palette.text)
    }
    val fill by animateColorAsState(look.fill, overlayMotion.fastEffectsSpec(), label = "fill")
    val content by animateColorAsState(look.content, overlayMotion.fastEffectsSpec(), label = "content")
    val corner by animateDpAsState(if (on) row / 2 else row / 4, overlayMotion.fastSpatialSpec(), label = "corner")
    val inset by animateDpAsState(if (on) 0.dp else 10.dp, overlayMotion.fastSpatialSpec(), label = "inset")
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    Row(
        Modifier.fillMaxWidth().height(row).padding(end = inset.coerceAtLeast(0.dp))
            .semantics { selected = on }
            .tappable(shape, onClick = onClick).background(fill)
            .padding(horizontal = row * 0.2f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val size = row * 0.6f
        when (val icon = item.icon) {
            is OverlayIcon.Picture -> DrawableImage(icon.drawable, Modifier.size(size))
            is OverlayIcon.Glyph -> Box(Modifier.size(size), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon.res), null, Modifier.size(size * 0.75f), tint = content)
            }
        }
        Spacer(Modifier.width(row * 0.2f))
        Column(Modifier.weight(1f)) {
            Text(
                item.title, style = flatText((row.value * 0.31f).sp, FontWeight.SemiBold, content),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (item.text.isNotEmpty()) {
                Text(
                    item.text, style = flatText((row.value * 0.2f).sp, color = content.copy(alpha = 0.8f)),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.current) {
            Text(stringResource(R.string.open), style = flatText((row.value * 0.2f).sp, color = content.copy(alpha = 0.8f)))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(10.dp).background(content, CircleShape))
        }
    }
}

@Composable
private fun GuideCard() {
    val pad = HomeOverlay.guidePad
    AnimatedContent(
        HomeOverlay.guideStep?.takeIf { LauncherPreview.profile == null },
        transitionSpec = {
            (slideInVertically(overlayMotion.defaultSpatialSpec()) { it } + fadeIn(overlayMotion.defaultEffectsSpec())) togetherWith
                (slideOutVertically(overlayMotion.fastSpatialSpec()) { it } + fadeOut(overlayMotion.fastEffectsSpec()))
        },
        label = "guide",
    ) { step ->
        if (step == null) return@AnimatedContent
        Row(
            Modifier.fillMaxWidth().padding(top = MARGIN).clip(RoundedCornerShape(28.dp)).background(Palette.tonal).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (pad.places.isNotEmpty()) {
                PadRing(pad.places, step.lit, Palette.onTonal, Palette.accent, Palette.onAccent, Modifier.size(72.dp))
                Spacer(Modifier.width(MARGIN))
            }
            Text(guideText(step, pad), Modifier.weight(1f), style = flatText(22.sp, FontWeight.SemiBold, Palette.onTonal))
            Icon(
                painterResource(UiR.drawable.ic_sl_close), stringResource(R.string.guide_skip),
                Modifier.size(56.dp).tappable(CircleShape) { HomeOverlay.skipGuide() }.padding(16.dp), tint = Palette.onTonal,
            )
        }
    }
}

@Composable
private fun guideText(step: GuideStep, pad: GuidePad) = when (step) {
    GuideStep.MOVE -> stringResource(R.string.guide_move)
    GuideStep.GO_IN -> stringResource(R.string.guide_go_in)
    GuideStep.GO_OUT -> stringResource(R.string.guide_go_out)
    GuideStep.CHANGE_MODE -> stringResource(R.string.guide_change_mode)
    GuideStep.REOPEN -> stringResource(R.string.guide_reopen, pad.opener.orEmpty())
    GuideStep.TOUCH -> stringResource(R.string.guide_touch)
}

/** The mode just changed to, for a moment. */
@Composable
internal fun ModePill(note: ModeNote?) {
    val places = HomeOverlay.guidePad.places
    AnimatedContent(
        note,
        Modifier.fillMaxSize(),
        transitionSpec = {
            (scaleIn(overlayMotion.defaultSpatialSpec(), 0.7f) + fadeIn(overlayMotion.fastEffectsSpec())) togetherWith
                (scaleOut(overlayMotion.fastSpatialSpec(), 0.85f) + fadeOut(overlayMotion.fastEffectsSpec()))
        },
        contentAlignment = Alignment.Center,
        label = "mode",
    ) { shown ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (shown == null) return@Box
            Row(
                Modifier.clip(RoundedCornerShape(40.dp)).background(Palette.accent).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (places.isNotEmpty()) {
                    PadRing(places, emptySet(), Palette.onAccent, Palette.onAccent, Palette.accent, Modifier.size(72.dp))
                    Spacer(Modifier.width(MARGIN))
                }
                Column {
                    Text(shown.name, style = flatText(30.sp, FontWeight.SemiBold, Palette.onAccent), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sides = listOf(PadPlace.LEFT, PadPlace.MIDDLE, PadPlace.RIGHT).mapNotNull { shown.does[it] }
                    if (sides.isNotEmpty()) {
                        Text(sides.joinToString("  ·  "), style = flatText(16.sp, color = Palette.onAccent), maxLines = 1)
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        shown.modes.indices.forEach { i ->
                            val width by animateDpAsState(if (i == shown.index) 24.dp else 8.dp, overlayMotion.fastSpatialSpec(), label = "dot")
                            Box(Modifier.size(width, 8.dp).background(Palette.onAccent.copy(alpha = if (i == shown.index) 1f else 0.4f), CircleShape))
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}
