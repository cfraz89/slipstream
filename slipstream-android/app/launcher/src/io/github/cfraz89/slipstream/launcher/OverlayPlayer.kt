@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.cfraz89.slipstream.launcher

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cfraz89.slipstream.Loaded
import kotlinx.coroutines.delay
import io.github.cfraz89.slipstream.ui.R as UiR

private val GAP = 12.dp
private val CORNER = 28.dp
private val CONTROL_MIN = 88.dp
private val CONTROL_MAX = 132.dp
/** Of the player's width. */
private const val CONTROL = 0.25f
/** Under the art, for the words and the progress. */
private val WORDS = 156.dp
/** Wider than this, of its height, the words go beside the art. */
private const val WIDE = 1.35f
/** Of the width, beside the words. */
private const val WIDE_ART = 0.4f
/** The other controls being 1. */
private const val TOGGLE_HEIGHT = 1.5f
private const val WORKED_SCALE = 0.9f
private const val WORKED_MS = 140L
private const val TICK_MS = 500L

/** What's playing, its controls stacked as the buttons that work them are. */
@Composable
internal fun Player(items: List<OverlayItem>, modifier: Modifier) {
    val player = HomeOverlay.nowPlaying ?: return
    Loaded(
        player.track, modifier, color = Palette.accent,
        failed = { Notice(UiR.drawable.ic_sl_warning, stringResource(R.string.playing_failed), stringResource(R.string.playing_no_access), modifier) },
    ) { track ->
        if (track == null) Idle(items, modifier) else Playing(track, items, modifier)
    }
}

@Composable
private fun Idle(items: List<OverlayItem>, modifier: Modifier) {
    Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
        Column(Modifier.size(CONTROL_MAX)) { for (item in items) Control(item, playing = false) }
        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.nothing_playing), style = flatText(28.sp, FontWeight.SemiBold))
        Text(stringResource(R.string.resume_last), style = flatText(20.sp, color = Palette.textSecondary))
    }
}

@Composable
private fun Playing(track: NowPlaying.Track, items: List<OverlayItem>, modifier: Modifier) {
    BoxWithConstraints(modifier.padding(vertical = GAP), contentAlignment = Alignment.Center) {
        val control = (maxWidth * CONTROL).coerceIn(CONTROL_MIN, CONTROL_MAX)
        val controls = @Composable { height: Dp ->
            Column(Modifier.size(control, height), Arrangement.spacedBy(8.dp)) { for (item in items) Control(item, track.playing) }
        }
        if (maxWidth > maxHeight * WIDE) {
            val art = minOf(maxHeight, maxWidth * WIDE_ART)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                Art(track, art)
                Words(track, Modifier.weight(1f))
                controls(art)
            }
        } else {
            val art = minOf(maxWidth - control - GAP, maxHeight - WORDS)
            Column(Modifier.width(art + GAP + control)) {
                Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                    Art(track, art)
                    controls(art)
                }
                Words(track, Modifier.padding(top = 16.dp))
            }
        }
    }
}

@Composable
private fun Art(track: NowPlaying.Track, size: Dp) {
    Crossfade(track.art, Modifier.size(size).clip(RoundedCornerShape(CORNER)).background(Palette.card), overlayMotion.defaultEffectsSpec(), "art") { art ->
        if (art != null) {
            val image = remember(art) { art.asImageBitmap() }
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(painterResource(UiR.drawable.ic_sl_music), null, Modifier.size(size * 0.4f), tint = Palette.textSecondary)
            }
        }
    }
}

@Composable
private fun Words(track: NowPlaying.Track, modifier: Modifier) {
    Column(modifier) {
        Text(track.title, style = flatText(30.sp, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOf(track.artist, track.app).filter { it.isNotEmpty() }.joinToString(" · "),
            style = flatText(20.sp, color = Palette.textSecondary), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        track.progress?.let { Progress(it, track.playing) }
    }
}

@Composable
private fun Progress(progress: NowPlaying.Progress, playing: Boolean) {
    val position by produceState(progress.position(SystemClock.elapsedRealtime()), progress, playing) {
        do {
            value = progress.position(SystemClock.elapsedRealtime())
            delay(TICK_MS)
        } while (playing)
    }
    LinearWavyProgressIndicator(
        { if (progress.length > 0) position / progress.length.toFloat() else 0f },
        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp),
        color = Palette.accent, trackColor = Palette.tonal,
        amplitude = { if (playing) 1f else 0f },
        // Still, so the picture only changes as it ticks.
        waveSpeed = 0.dp,
    )
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        for (time in listOf(position, progress.length)) {
            Text(DateUtils.formatElapsedTime(time / 1000), style = flatText(16.sp, color = Palette.textSecondary))
        }
    }
}

/** Dips as the device's buttons work it. */
@Composable
private fun ColumnScope.Control(item: OverlayItem, playing: Boolean) {
    val control = (item.look as ItemLook.Media).control
    val toggle = control == MediaKeys.TOGGLE
    val worked = HomeOverlay.worked
    val first = remember { worked }
    var dipped by remember { mutableStateOf(false) }
    LaunchedEffect(worked) {
        if (worked == null || worked === first || worked.control != control) return@LaunchedEffect
        dipped = true
        delay(WORKED_MS)
        dipped = false
    }
    val scale by animateFloatAsState(if (dipped) WORKED_SCALE else 1f, overlayMotion.fastSpatialSpec(), label = "worked")
    val round by animateFloatAsState(if (toggle && !playing) 1f else 0f, overlayMotion.defaultSpatialSpec(), label = "round")
    val lit = toggle || dipped
    val (icon, title) = when (control) {
        MediaKeys.PREVIOUS -> R.drawable.ic_skip_previous to R.string.playing_previous
        MediaKeys.NEXT -> R.drawable.ic_skip_next to R.string.playing_next
        else -> if (playing) UiR.drawable.ic_sl_pause to R.string.pause else UiR.drawable.ic_sl_play to R.string.play
    }
    BoxWithConstraints(
        Modifier.weight(if (toggle) TOGGLE_HEIGHT else 1f).fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale },
    ) {
        val corner = CORNER + (minOf(maxWidth, maxHeight) / 2 - CORNER) * round
        Box(
            Modifier.fillMaxSize().tappable(RoundedCornerShape(corner.coerceAtLeast(0.dp))) { HomeOverlay.touch(Section.MEDIA, item) }
                .background(if (lit) Palette.accent else Palette.card),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon), stringResource(title), Modifier.size(if (toggle) 60.dp else 44.dp),
                tint = if (lit) Palette.onAccent else Palette.text,
            )
        }
    }
}
