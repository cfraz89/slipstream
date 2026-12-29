package io.github.cfraz89.slipstream.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import io.github.cfraz89.slipstream.DrawableImage

internal const val GRID_COLUMNS = 4

/** Of a list's row. */
private const val TILE = 1.55f
private const val TILE_ICON = 0.7f
private const val TILE_TOP = 0.2f

/** [items] are all apps. [chosen], if any, is kept in view, and highlighted while [focused]. */
@Composable
internal fun AppGrid(section: Section, chosen: Int?, focused: Boolean, items: List<DashItem>, row: Dp, entry: Entry, end: Dp, modifier: Modifier) {
    val dash = LocalDash.current
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val centre = with(LocalDensity.current) { ((maxHeight - row * TILE) / 2).roundToPx() }
        val grid = if (chosen == null) rememberLazyGridState() else rememberLazyGridState(chosen, -centre)
        if (chosen != null) LaunchedEffect(chosen, items.getOrNull(chosen)?.look) { grid.centre(chosen) }
        LazyVerticalGrid(
            GridCells.Fixed(GRID_COLUMNS), Modifier.fillMaxSize(), grid,
            contentPadding = PaddingValues(vertical = end),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(items, key = { _, item -> item.key.name }) { index, item ->
                val name = item.key.name
                val flies = section == Section.SHORTCUTS
                val placed = if (!flies) Modifier else with(LocalDensity.current) {
                    val side = (row * TILE_ICON).toPx()
                    val top = (row * TILE_TOP).toPx()
                    Modifier.iconPlaced({ Rect(Offset((it.width - side) / 2, top), Size(side, side)) }) { entry.dash[name] = it }
                }
                Box(Modifier.animateItem().then(placed)) {
                    AppTile(item.look as ItemLook.App, focused && index == chosen, row, entry, { flies && entry.flies(name) }) {
                        dash.touch(section, item)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppTile(app: ItemLook.App, on: Boolean, row: Dp, entry: Entry, flies: () -> Boolean, onClick: () -> Unit) {
    val look = highlight(on)
    Box(
        Modifier.semantics { selected = on }
            .graphicsLayer {
                alpha = entry.alpha
                scaleX = lerp(0.8f, 1f, entry.progress())
                scaleY = scaleX
            }
            .fillMaxWidth().height(row * TILE).tappable(RoundedCornerShape(ITEM_CORNER), onClick = onClick).background(look.fill),
    ) {
        Column(
            Modifier.fillMaxSize().padding(start = 6.dp, end = 6.dp, top = row * TILE_TOP),
            Arrangement.spacedBy(row * 0.08f), Alignment.CenterHorizontally,
        ) {
            DrawableImage(app.icon, Modifier.size(row * TILE_ICON).graphicsLayer { alpha = if (flies()) 0f else 1f })
            Text(
                app.title, style = flatText((row.value * 0.26f).sp, FontWeight.SemiBold, look.content),
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (app.current) {
            val open = stringResource(R.string.open)
            Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(10.dp).background(look.content, CircleShape).semantics { contentDescription = open })
        }
    }
}

/** Brings the row of the item at [index] to the middle, as near as the grid's ends allow. */
private suspend fun LazyGridState.centre(index: Int) {
    fun off() = layoutInfo.run {
        visibleItemsInfo.firstOrNull { it.index == index }
            ?.let { it.offset.y + it.size.height / 2f - (viewportStartOffset + viewportEndOffset) / 2f }
    }
    if (off() == null) {
        animateScrollToItem(index)
        off()?.let { scrollBy(it) }
    } else {
        off()?.let { animateScrollBy(it, dashMotion.defaultSpatialSpec()) }
    }
}
