package io.github.cfraz89.slipstream

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.launcher.HomePart
import io.github.cfraz89.slipstream.launcher.Prefs
import io.github.cfraz89.slipstream.launcher.Wallpapers
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** The head unit launcher's clock, weather and media, grid and wallpaper, for the profile; [onChange] reads afresh. */
@Composable
fun LauncherCard(context: Context, onChange: () -> Unit) {
    SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
        for (part in HomePart.entries) {
            val shown = part.shown(context)
            val icon = when (part) {
                HomePart.CLOCK -> R.drawable.ic_sl_clock
                HomePart.WEATHER -> io.github.cfraz89.slipstream.launcher.R.drawable.ic_weather_partly
                HomePart.MEDIA -> R.drawable.ic_sl_music
            }
            ListRow(Leading.Glyph(icon), part.title, trailing = { RowSwitch(shown) }) {
                part.setShown(context, !shown)
                onChange()
            }
        }
        Stepper("Columns", Prefs.MIN_COLUMNS, Prefs.MAX_COLUMNS, Prefs.columns(context)) {
            Prefs.setColumns(context, it)
            onChange()
        }
        Stepper("Rows", Prefs.MIN_ROWS, Prefs.MAX_ROWS, Prefs.rows(context)) {
            Prefs.setRows(context, it)
            onChange()
        }
        WallpaperRow(context, onChange)
    }
}

/** A setting's label, then − value +. */
@Composable
private fun Stepper(label: String, min: Int, max: Int, value: Int, write: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 20.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        FilledTonalIconButton(onClick = { write((value - 1).coerceAtLeast(min)) }, enabled = value > min) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        Text(value.toString(), Modifier.width(48.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        FilledTonalIconButton(onClick = { write((value + 1).coerceAtMost(max)) }, enabled = value < max) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
    }
}

private val WALLPAPERS = listOf(
    Wallpapers.PHONE to "The phone's wallpaper",
    Wallpapers.BUILT_IN to "Built-in",
    Wallpapers.PHOTO to "A photo",
)

/** The wallpaper, picked from the phone's, the built-in one, or a photo through the system picker. */
@Composable
private fun WallpaperRow(context: Context, onChange: () -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    val choice = Wallpapers.choice(context)
    // The system photo picker needs no storage permission.
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val uri = it.data?.data
        if (it.resultCode != Activity.RESULT_OK || uri == null) return@rememberLauncherForActivityResult
        Thread({
            Wallpapers.savePhoto(context, uri)
            (context as? Activity)?.runOnUiThread(onChange)
        }, "slipstream-photo").start()
    }
    ListRow(
        Leading.Glyph(io.github.cfraz89.slipstream.ui.R.drawable.ic_sl_screen), "Wallpaper",
        WALLPAPERS.firstOrNull { it.first == choice }?.second, trailing = { Chevron() },
    ) { choosing = true }
    if (choosing) {
        ChoiceDialog("Wallpaper", WALLPAPERS.map { it.second }, WALLPAPERS.indexOfFirst { it.first == choice }, { choosing = false }) {
            choosing = false
            val picked = WALLPAPERS[it].first
            if (picked == Wallpapers.PHOTO) {
                photo.launch(Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"))
            } else {
                Wallpapers.choose(context, picked)
                onChange()
            }
        }
    }
}
