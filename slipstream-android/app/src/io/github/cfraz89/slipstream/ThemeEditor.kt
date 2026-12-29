package io.github.cfraz89.slipstream

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.launcher.Theme
import io.github.cfraz89.slipstream.launcher.ThemePicture
import io.github.cfraz89.slipstream.ui.R as UiR

/** [profile]'s, as the dash's Settings choose it too. */
@Composable
fun ThemeEditor(context: Context, profile: String) {
    val chosen by remember(profile) { PrefState(Profiles.prefsOf(context, profile)) { PhoneTheme.chosen(context, profile) } }
    val motion = MaterialTheme.motionScheme
    HeadingNote("While connected, this phone's apps use it too")
    SegmentedList {
        for (theme in Theme.entries) ListItem(
            selected = theme == chosen,
            onClick = { PhoneTheme.choose(context, profile, theme) },
            leadingContent = { ThemePicture(theme, Modifier.size(84.dp, 56.dp).clip(RoundedCornerShape(12.dp))) },
            trailingContent = {
                AnimatedVisibility(theme == chosen, enter = fadeIn(motion.fastEffectsSpec()), exit = fadeOut(motion.fastEffectsSpec())) {
                    Icon(painterResource(UiR.drawable.ic_sl_check), "Chosen", tint = MaterialTheme.colorScheme.primary)
                }
            },
            shapes = ListItemDefaults.segmentShapes(choice = true),
            colors = ListItemDefaults.segmentColors(choice = true),
        ) { Text(stringResource(theme.title)) }
    }
}
