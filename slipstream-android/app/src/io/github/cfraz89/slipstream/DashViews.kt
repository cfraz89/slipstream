package io.github.cfraz89.slipstream

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.launcher.AppsView
import io.github.cfraz89.slipstream.launcher.QuickSetting
import io.github.cfraz89.slipstream.launcher.Section

/** How each of the dash's sections of apps lays them out, by profile. */
object DashViews {
    private val sections = QuickSetting.entries.mapNotNull { it.views }

    private fun key(section: Section) = "view:${section.name}"

    fun chosen(context: Context, profile: String): Map<Section, AppsView> {
        val prefs = Profiles.prefsOf(context, profile)
        return sections.associateWith { section ->
            val stored = prefs.getString(key(section), null)
            AppsView.entries.firstOrNull { it.name == stored } ?: AppsView.LIST
        }
    }

    fun choose(context: Context, profile: String, section: Section, view: AppsView) =
        Profiles.prefsOf(context, profile).edit().putString(key(section), view.name).apply()
}

/** [profile]'s, as the dash's Settings choose them too. */
@Composable
fun DashViewsEditor(context: Context, profile: String) {
    val chosen by remember(profile) { PrefState(Profiles.prefsOf(context, profile)) { DashViews.chosen(context, profile) } }
    SegmentedList {
        for ((section, view) in chosen) Row(
            Modifier.segment().padding(16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            GlyphBadge(section.icon)
            Text(stringResource(section.title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            ConnectedChoice(AppsView.entries, view, { DashViews.choose(context, profile, section, it) }) {
                Icon(painterResource(it.icon), null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text(stringResource(it.title))
            }
        }
    }
}
