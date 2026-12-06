package io.github.cfraz89.slipstream

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.cfraz89.slipstream.ui.R as UiR

@Composable
fun RemoteButtonsRow(context: Context, onChange: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val grid = RemoteButtons.grid(context)
    ListRow(
        Leading.Glyph(UiR.drawable.ic_sl_edit), "Edit remote buttons", "${grid.columns} × ${grid.rows}",
        trailing = { Chevron() },
    ) { open = true }
    if (open) {
        RemoteButtonsScreen(context) {
            open = false
            onChange()
        }
    }
}

@Composable
private fun RemoteButtonsScreen(context: Context, onClose: () -> Unit) {
    var grid by remember { mutableStateOf(RemoteButtons.grid(context)) }
    var editing by remember { mutableStateOf<Int?>(null) }
    fun write(new: RemoteButtons.Grid) {
        grid = new
        RemoteButtons.save(context, new)
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Page {
            TopBar("Remote buttons", onClose)
            SectionCard(MaterialTheme.colorScheme.surfaceContainer) {
                Stepper("Columns", RemoteButtons.MIN, RemoteButtons.MAX, grid.columns, UiR.drawable.ic_sl_columns) {
                    write(grid.copy(columns = it))
                }
                Stepper("Rows", RemoteButtons.MIN, RemoteButtons.MAX, grid.rows, UiR.drawable.ic_sl_rows) {
                    write(grid.copy(rows = it))
                }
            }
            Heading("Buttons")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (r in 0 until grid.rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (c in 0 until grid.columns) {
                            val index = r * grid.columns + c
                            Column(
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable { editing = index }
                                    .padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    grid.label(index), style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                )
                                Text(
                                    "Button ${index + 1}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { index ->
        LabelDialog(index, grid.label(index), { editing = null }) { label ->
            val labels = List(maxOf(grid.labels.size, index + 1)) { grid.labels.getOrElse(it) { "" } }.toMutableList()
            labels[index] = label
            write(grid.copy(labels = labels))
            editing = null
        }
    }
}

@Composable
private fun LabelDialog(index: Int, current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var label by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Button ${index + 1}") },
        text = { OutlinedTextField(label, { label = it }, label = { Text("Label") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(label.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
