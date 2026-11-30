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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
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
                trailing = { Chevron() },
                supportingIcon = UiR.drawable.ic_sl_bluetooth,
            ) { onOpen(profile.id) }
        }
    }
    Row(Modifier.padding(start = 16.dp, top = 12.dp)) {
        FilledButton("Add profile") { onOpen(Profiles.add(context, "", ProfileIcon.SCREEN).id) }
    }
}

/**
 * [profile]'s name and icon, whether it's the default, and deleting it. The name is saved as it's
 * typed, [onRenamed] telling the screen; [onChange] has the screen read afresh, and [onDeleted]
 * leave it.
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
    val isDefault = Profiles.default(context).id == profile.id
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
        // There's always a default: another profile ticked takes it over, so it can't be unticked here.
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .toggleable(isDefault, enabled = !isDefault) {
                    Profiles.setDefault(context, profile.id)
                    onChange()
                }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = isDefault, onCheckedChange = null, enabled = !isDefault, modifier = Modifier.padding(12.dp))
            Spacer(Modifier.width(4.dp))
            Column {
                Text("Default profile", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Used by head units without a profile of their own",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
    if (Profiles.all(context).size > 1) {
        Row(Modifier.padding(start = 8.dp, top = 4.dp)) {
            PlainButton("Delete profile") { confirming = true }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Delete ${profile.name}?") },
            text = { Text("Its head units will use the default profile.") },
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
