package io.github.cfraz89.slipstream.launcher

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.DrawableImage
import io.github.cfraz89.slipstream.Loadable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val CORNER = 20.dp
private val ICON = 64.dp

/** How the app highlighted last looked, or its icon; [ratio] is the display's. */
@Composable
internal fun AppPreview(item: OverlayItem, ratio: Float, modifier: Modifier, onClick: () -> Unit) {
    AnimatedContent(
        item,
        modifier,
        transitionSpec = {
            (fadeIn(overlayMotion.defaultEffectsSpec()) + scaleIn(overlayMotion.defaultSpatialSpec(), 0.92f)) togetherWith
                fadeOut(overlayMotion.fastEffectsSpec())
        },
        contentAlignment = Alignment.Center,
        contentKey = { it.key.name },
        label = "preview",
    ) { shown ->
        val shot by produceState<Loadable<Bitmap?>>(Loadable.Loading) {
            value = withContext(Dispatchers.IO) { Loadable.of { HomeOverlay.snapshot(shown.key.name) } }
        }
        Box(Modifier.fillMaxSize(), Alignment.Center) {
            Box(
                Modifier.aspectRatio(ratio).tappable(RoundedCornerShape(CORNER), onClick = onClick).background(Palette.tonal),
                Alignment.Center,
            ) {
                Crossfade(shot, animationSpec = overlayMotion.defaultEffectsSpec(), label = "snapshot") { loaded ->
                    val bitmap = loaded.getOrNull()
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        when {
                            bitmap != null -> Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            loaded !is Loadable.Loading -> DrawableImage((shown.look as? ItemLook.App)?.icon, Modifier.size(ICON))
                        }
                    }
                }
            }
        }
    }
}
