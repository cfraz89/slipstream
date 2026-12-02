package io.github.cfraz89.slipstream

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.cfraz89.slipstream.ui.R as UiR

/** Each profile with its head units, a tap opening it, [onOpen]; and a new one to add, opened. */
@Composable
fun ProfilesSection(context: Context, onOpen: (String) -> Unit) {
    Heading("Profiles")
    HeadingNote("Settings for each head unit. Pick one to change it")
    SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
        for (profile in Profiles.all(context)) {
            ListRow(
                Leading.Glyph(profile.icon.res),
                profile.name,
                headUnitsSummary(context, profile.id),
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val enabled = Profiles.enabled(context, profile.id)
                        Icon(
                            painterResource(if (enabled) UiR.drawable.ic_sl_check else UiR.drawable.ic_sl_close),
                            if (enabled) "Enabled" else "Disabled",
                            tint = if (enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Chevron()
                    }
                },
                supportingIcon = UiR.drawable.ic_sl_bluetooth,
            ) { onOpen(profile.id) }
        }
    }
    Row(Modifier.padding(start = 16.dp, top = 12.dp)) {
        FilledButton("Add profile") { onOpen(Profiles.add(context, "", ProfileIcon.SCREEN).id) }
    }
}

/**
 * [profile]'s name and icon, and deleting it; not for the default, which keeps its own. The name
 * is saved as it's typed, [onRenamed] telling the screen; [onChange] has the screen read afresh,
 * and [onDeleted] leave it.
 */
@Composable
fun ProfileIdentity(
    context: Context,
    profile: Profile,
    onRenamed: (String) -> Unit,
    onChange: () -> Unit,
    onDeleted: () -> Unit,
) {
    var name by remember(profile.id) { mutableStateOf(profile.name) }
    var confirming by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    SectionCard(colors.surfaceContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OutlinedTextField(
                name,
                {
                    name = it
                    Profiles.update(context, profile.id, it, profile.icon)
                    onRenamed(it)
                },
                Modifier.fillMaxWidth(),
                label = { Text("Name") },
                singleLine = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (choice in ProfileIcon.entries) {
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (choice == profile.icon) colors.secondaryContainer else colors.surfaceContainerHigh)
                            .clickable {
                                Profiles.update(context, profile.id, name, choice)
                                onChange()
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(painterResource(choice.res), null)
                        Text(choice.title, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable { confirming = true }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(UiR.drawable.ic_sl_delete), null, tint = colors.tertiary)
            Spacer(Modifier.width(12.dp))
            Text("Delete profile", style = MaterialTheme.typography.bodyLarge, color = colors.tertiary)
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Delete ${profile.name}?") },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    Profiles.remove(context, setOf(profile.id))
                    onDeleted()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
        )
    }
}
