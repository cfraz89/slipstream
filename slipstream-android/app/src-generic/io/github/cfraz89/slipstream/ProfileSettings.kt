package io.github.cfraz89.slipstream

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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

/** A profile open for its name and icon: [profile] null for a new one. */
private class EditingProfile(val profile: Profile?)

/**
 * Each profile with its head units, a tap opening its settings, [onOpen]; a long press picks some
 * to rename or delete; and a new one to add, named first. [onChange] has the screen read afresh.
 */
@Composable
fun ProfilesSection(context: Context, onOpen: (String) -> Unit, onChange: () -> Unit) {
    var editing by remember { mutableStateOf<EditingProfile?>(null) }
    var picked by remember { mutableStateOf(emptySet<String>()) }
    var confirming by remember { mutableStateOf(false) }
    val all = Profiles.all(context)
    val active = Profiles.active(context)?.id
    if (picked.isEmpty()) {
        Heading("Profiles")
        HeadingNote("Settings for each head unit. Pick one to change it")
    } else {
        BackHandler { picked = emptySet() }
        Row(Modifier.heightIn(min = 56.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { picked = emptySet() }) {
                Icon(painterResource(UiR.drawable.ic_sl_close), "Cancel")
            }
            Spacer(Modifier.width(8.dp))
            Text("${picked.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (picked.size == 1) {
                IconButton(onClick = { editing = EditingProfile(all.first { it.id in picked }) }) {
                    Icon(painterResource(UiR.drawable.ic_sl_edit), "Rename")
                }
            }
            // At least one has to stay.
            IconButton(onClick = { confirming = true }, enabled = picked.size < all.size) {
                Icon(painterResource(UiR.drawable.ic_sl_delete), "Delete")
            }
        }
    }
    SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
        for (profile in all) {
            fun toggle() {
                picked = if (profile.id in picked) picked - profile.id else picked + profile.id
            }
            ListRow(
                Leading.Glyph(profile.icon.res),
                profile.name,
                headUnitsSummary(context, profile.id),
                trailing = {
                    if (profile.id == active) {
                        Text("In use", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                    } else if (picked.isEmpty()) {
                        Chevron()
                    }
                },
                supportingIcon = UiR.drawable.ic_sl_bluetooth,
                selected = profile.id in picked,
                onLongClick = { toggle() },
            ) {
                if (picked.isNotEmpty()) toggle() else onOpen(profile.id)
            }
        }
    }
    if (picked.isEmpty()) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp)) {
            FilledButton("Add profile") { editing = EditingProfile(null) }
        }
    }
    run {
        editing?.let { e ->
            ProfileDialog(
                e.profile,
                Profiles.defaultName(all.size),
                onDone = { name, icon ->
                    editing = null
                    picked = emptySet()
                    if (e.profile == null) {
                        onOpen(Profiles.add(context, name, icon).id)
                    } else {
                        Profiles.update(context, e.profile.id, name, icon)
                        onChange()
                    }
                },
                onDismiss = { editing = null },
            )
        }
        if (confirming) {
            val names = all.filter { it.id in picked }.map { it.name }
            AlertDialog(
                onDismissRequest = { confirming = false },
                title = { Text(if (names.size == 1) "Delete ${names[0]}?" else "Delete ${names.size} profiles?") },
                confirmButton = {
                    TextButton(onClick = {
                        Profiles.remove(context, picked)
                        picked = emptySet()
                        confirming = false
                        onChange()
                    }) { Text("Delete") }
                },
                dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
            )
        }
    }
}

/** A profile's name and icon: [profile]'s to edit, or a new one's, offered [defaultName]. */
@Composable
private fun ProfileDialog(
    profile: Profile?,
    defaultName: String,
    onDone: (String, ProfileIcon) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(profile?.name ?: defaultName) }
    var icon by remember { mutableStateOf(profile?.icon ?: ProfileIcon.SCREEN) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (profile == null) "New profile" else "Edit profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (choice in ProfileIcon.entries) {
                        val chosen = choice == icon
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                                .clickable { icon = choice }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(painterResource(choice.res), null)
                            Text(choice.title, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(name, icon) }) { Text(if (profile == null) "Add" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
