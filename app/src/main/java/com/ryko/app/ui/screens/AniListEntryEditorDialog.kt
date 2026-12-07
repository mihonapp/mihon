package com.ryko.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import com.ryko.app.data.news.AniListAccountEntryEntity

data class AniListEntryEditValues(
    val status: String,
    val score: Double,
    val progress: Int,
    val progressVolumes: Int,
    val repeat: Int,
    val priority: Int,
    val notes: String,
    val isPrivate: Boolean,
    val hiddenFromStatusLists: Boolean,
    val customLists: List<String>
)

@Composable
fun AniListEntryEditorDialog(
    entry: AniListAccountEntryEntity,
    onDismiss: () -> Unit,
    onSave: (AniListEntryEditValues) -> Unit
) {
    var status by remember(entry.mediaId) { mutableStateOf(entry.status) }
    var statusExpanded by remember { mutableStateOf(false) }
    var score by remember(entry.mediaId) { mutableStateOf(entry.score.toString()) }
    var progress by remember(entry.mediaId) { mutableStateOf(entry.progress.toString()) }
    var volumes by remember(entry.mediaId) { mutableStateOf(entry.progressVolumes.toString()) }
    var repeat by remember(entry.mediaId) { mutableStateOf(entry.repeat.toString()) }
    var priority by remember(entry.mediaId) { mutableStateOf(entry.priority.toString()) }
    var notes by remember(entry.mediaId) { mutableStateOf(entry.notes) }
    var customLists by remember(entry.mediaId) {
        mutableStateOf(
            runCatching {
                val array = org.json.JSONArray(entry.customListsJson)
                (0 until array.length()).joinToString(", ") { array.optString(it) }
            }.getOrDefault("")
        )
    }
    var isPrivate by remember(entry.mediaId) { mutableStateOf(entry.isPrivate) }
    var hidden by remember(entry.mediaId) { mutableStateOf(entry.hiddenFromStatusLists) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit AniList entry") },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { statusExpanded = true }) { Text("Status: $status  ▾") }
                DropdownMenu(expanded = statusExpanded, onDismissRequest = { statusExpanded = false }) {
                    listOf("CURRENT", "PLANNING", "COMPLETED", "PAUSED", "DROPPED", "REPEATING").forEach {
                        DropdownMenuItem(text = { Text(it) }, onClick = {
                            status = it
                            statusExpanded = false
                        })
                    }
                }
                OutlinedTextField(score, { score = it }, Modifier.fillMaxWidth(), label = { Text("Score") }, singleLine = true)
                OutlinedTextField(progress, { progress = it }, Modifier.fillMaxWidth(), label = {
                    Text(if (entry.mediaType == "ANIME") "Episodes watched" else "Chapters read")
                }, singleLine = true)
                if (entry.mediaType == "MANGA") {
                    OutlinedTextField(volumes, { volumes = it }, Modifier.fillMaxWidth(), label = { Text("Volumes read") }, singleLine = true)
                }
                OutlinedTextField(repeat, { repeat = it }, Modifier.fillMaxWidth(), label = { Text("Repeat / reread count") }, singleLine = true)
                OutlinedTextField(priority, { priority = it }, Modifier.fillMaxWidth(), label = { Text("Priority (0–2)") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 2)
                OutlinedTextField(customLists, { customLists = it }, Modifier.fillMaxWidth(),
                    label = { Text("Custom lists (comma-separated)") }, singleLine = false)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    Text("Private entry")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = hidden, onCheckedChange = { hidden = it })
                    Text("Hide from status lists")
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    AniListEntryEditValues(
                        status = status,
                        score = score.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0,
                        progress = progress.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        progressVolumes = volumes.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        repeat = repeat.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        priority = priority.toIntOrNull()?.coerceIn(0, 2) ?: 0,
                        notes = notes,
                        isPrivate = isPrivate,
                        hiddenFromStatusLists = hidden,
                        customLists = customLists.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
                    )
                )
            }) { Text("Save to AniList") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
