package com.ryko.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ryko.app.data.news.AniListAccountEntryEntity
import kotlin.math.roundToInt

data class AniListEntryEditValues(
    val status: String, val score: Double, val progress: Int, val progressVolumes: Int,
    val repeat: Int, val priority: Int, val notes: String, val isPrivate: Boolean,
    val hiddenFromStatusLists: Boolean, val customLists: List<String>
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AniListEntryEditorDialog(
    entry: AniListAccountEntryEntity,
    availableCustomLists: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (AniListEntryEditValues) -> Unit,
    saving: Boolean = false,
    maxProgress: Int = 0,
    onDelete: (() -> Unit)? = null
) {
    var status by remember(entry.mediaId, entry.entryId) { mutableStateOf(entry.status) }
    var score by remember(entry.mediaId, entry.entryId) { mutableFloatStateOf(entry.score.toFloat().coerceIn(0f, 10f)) }
    val progressLimit = maxProgress.takeIf { it > 0 }
    var progress by remember(entry.mediaId, entry.entryId, progressLimit) {
        mutableStateOf(entry.progress.coerceAtLeast(0).let { if (progressLimit != null) it.coerceAtMost(progressLimit) else it }.toString())
    }
    var volumes by remember(entry.mediaId, entry.entryId) { mutableStateOf(entry.progressVolumes.toString()) }
    var repeat by remember(entry.mediaId, entry.entryId) { mutableStateOf(entry.repeat.toString()) }
    var priority by remember(entry.mediaId, entry.entryId) { mutableIntStateOf(entry.priority.coerceIn(0, 2)) }
    var notes by remember(entry.mediaId, entry.entryId) { mutableStateOf(entry.notes) }
    var newCustomListName by remember(entry.mediaId, entry.entryId) { mutableStateOf("") }
    var customLists by remember(entry.mediaId, entry.entryId) {
        mutableStateOf(runCatching {
            val a = org.json.JSONArray(entry.customListsJson)
            (0 until a.length()).joinToString(", ") { a.optString(it) }
        }.getOrDefault(""))
    }
    var isPrivate by remember(entry.mediaId, entry.entryId) { mutableStateOf(entry.isPrivate) }
    var hidden by remember(entry.mediaId, entry.entryId) { mutableStateOf(entry.hiddenFromStatusLists) }
    var more by remember { mutableStateOf(false) }
    var notesOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val anime = entry.mediaType == "ANIME"
    val statusOptions = listOf(
        "CURRENT" to if (anime) "Watching" else "Reading",
        "REPEATING" to if (anime) "Rewatching" else "Rereading",
        "COMPLETED" to "Completed", "PLANNING" to "Planning",
        "PAUSED" to "Paused", "DROPPED" to "Dropped"
    )
    val originalLists = remember(entry.mediaId, entry.entryId) {
        runCatching {
            val a = org.json.JSONArray(entry.customListsJson)
            (0 until a.length()).joinToString(", ") { a.optString(it) }
        }.getOrDefault("")
    }
    val dirty = status != entry.status || score.toDouble() != entry.score.coerceIn(0.0, 10.0) ||
        progress.toIntOrNull() != entry.progress || volumes.toIntOrNull() != entry.progressVolumes ||
        repeat.toIntOrNull() != entry.repeat || priority != entry.priority || notes != entry.notes ||
        isPrivate != entry.isPrivate || hidden != entry.hiddenFromStatusLists || customLists != originalLists

    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = {
            Box(Modifier.padding(top = 12.dp, bottom = 8.dp).size(38.dp, 5.dp)
                .clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .45f)))
        }
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss, enabled = !saving) { Icon(Icons.Default.Close, "Close") }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text("Edit entry", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (entry.entryId > 0) "Update your AniList entry" else "Add to your AniList library",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (saving) CircularProgressIndicator(Modifier.size(23.dp), strokeWidth = 2.dp)
                else Button(onClick = {
                    onSave(AniListEntryEditValues(
                        status, score.toDouble(),
                        progress.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        volumes.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        repeat.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                        priority, notes, isPrivate, hidden,
                        customLists.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
                    ))
                }, enabled = dirty) { Text("Save") }
            }

            Column(
                Modifier.weight(1f, fill = false).heightIn(max = 650.dp)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (entry.cover.isNotBlank()) coil3.compose.AsyncImage(
                        model = entry.cover, contentDescription = entry.title,
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(14.dp))
                    ) else Surface(Modifier.size(64.dp), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {}
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (anime) "ANIME" else "MANGA", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("YOUR STATUS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    statusOptions.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { (value, label) ->
                                val selected = status == value
                                Surface(
                                    onClick = { status = value }, modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(15.dp),
                                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                                    border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
                                ) {
                                    Column(Modifier.padding(vertical = 11.dp, horizontal = 3.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Icon(when (value) {
                                            "CURRENT" -> Icons.Default.PlayArrow
                                            "REPEATING" -> Icons.Default.Repeat
                                            "COMPLETED" -> Icons.Default.Check
                                            "PLANNING" -> Icons.Default.Bookmark
                                            "PAUSED" -> Icons.Default.Pause
                                            else -> Icons.Default.Close
                                        }, null)
                                        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("PROGRESS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(if (anime) "Episodes watched" else "Chapters read",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    CounterControl(
                        value = progress,
                        onValue = { raw ->
                            val parsed = raw.toIntOrNull()
                            progress = if (parsed == null) raw.filter(Char::isDigit).take(6)
                                else parsed.coerceAtLeast(0).let { if (progressLimit != null) it.coerceAtMost(progressLimit) else it }.toString()
                        },
                        onMinus = { progress = ((progress.toIntOrNull() ?: 0) - 1).coerceAtLeast(0).toString() },
                        onPlus = { progress = ((progress.toIntOrNull() ?: 0) + 1).let { if (progressLimit != null) it.coerceAtMost(progressLimit) else it }.toString() },
                        limit = progressLimit,
                        label = if (anime) "Episodes watched" else "Chapters read"
                    )
                    if (!anime) {
                        Text("VOLUMES READ", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        CounterControl(volumes, { volumes = it },
                            { volumes = ((volumes.toIntOrNull() ?: 0) - 1).coerceAtLeast(0).toString() },
                            { volumes = ((volumes.toIntOrNull() ?: 0) + 1).toString() })
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("YOUR SCORE", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(if (score == 0f) "No score" else score.roundToInt().toString() + " / 10",
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(value = score, onValueChange = { score = it.roundToInt().toFloat() },
                        valueRange = 0f..10f, steps = 9)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("No score", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("10 · Masterpiece", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("DATES", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Date editing is not connected to the current AniList sync model yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("CUSTOM LISTS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Text("Select one or more lists for quick organisation.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val selectedNames = customLists.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    val quickLists = (availableCustomLists + selectedNames).distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
                    if (quickLists.isNotEmpty()) {
                        quickLists.chunked(3).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                row.forEach { listName ->
                                    val chosen = selectedNames.any { it.equals(listName, true) }
                                    FilterChip(
                                        selected = chosen,
                                        onClick = {
                                            val updated = if (chosen) selectedNames.filterNot { it.equals(listName, true) }
                                                else selectedNames + listName
                                            customLists = updated.distinctBy { it.lowercase() }.joinToString(", ")
                                        },
                                        label = { Text(listName, maxLines = 1) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                (row.size until 3).forEach { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else {
                        Text("No custom lists yet. Create your first one below.", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = newCustomListName, onValueChange = { newCustomListName = it },
                            modifier = Modifier.weight(1f), singleLine = true, label = { Text("New list name") })
                        Button(onClick = {
                            val name = newCustomListName.trim()
                            if (name.isNotBlank() && selectedNames.none { it.equals(name, true) }) {
                                customLists = (selectedNames + name).joinToString(", ")
                            }
                            newCustomListName = ""
                        }, enabled = newCustomListName.isNotBlank()) { Text("Add") }
                    }
                }

                Surface(onClick = { more = !more }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Additional settings", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text("Priority, repeat, lists, privacy and notes", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Default.ExpandMore, if (more) "Collapse" else "Expand")
                    }
                }
                if (more) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("PRIORITY", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            listOf(0 to "Low", 1 to "Medium", 2 to "High").forEach { (v, label) ->
                                FilterChip(selected = priority == v, onClick = { priority = v },
                                    label = { Text(label) }, modifier = Modifier.weight(1f))
                            }
                        }
                        Text(if (anime) "REWATCH COUNT" else "REREAD COUNT",
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        CounterControl(repeat, { repeat = it },
                            { repeat = ((repeat.toIntOrNull() ?: 0) - 1).coerceAtLeast(0).toString() },
                            { repeat = ((repeat.toIntOrNull() ?: 0) + 1).toString() })
                        OutlinedTextField(customLists, { customLists = it }, Modifier.fillMaxWidth(),
                            label = { Text("Custom lists") }, supportingText = { Text("List names separated by commas") })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VisibilityOff, null)
                            Spacer(Modifier.width(10.dp))
                            Text("Hide from status lists", Modifier.weight(1f))
                            Switch(hidden, { hidden = it })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, null)
                            Spacer(Modifier.width(10.dp))
                            Text("Private entry", Modifier.weight(1f))
                            Switch(isPrivate, { isPrivate = it })
                        }
                        Surface(onClick = { notesOpen = !notesOpen }, shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer) {
                            Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Notes, null)
                                Spacer(Modifier.width(10.dp))
                                Text("Personal notes", Modifier.weight(1f))
                                Icon(Icons.Default.ExpandMore, null)
                            }
                        }
                        if (notesOpen) OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(),
                            label = { Text("Your notes") }, minLines = 3)
                        if (entry.entryId > 0 && onDelete != null) {
                            TextButton(onClick = { confirmDelete = true }, enabled = !saving) {
                                Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.width(8.dp))
                                Text("Delete AniList entry", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") }
                    Button(onClick = {
                        onSave(AniListEntryEditValues(
                            status, score.toDouble(),
                            progress.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            volumes.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            repeat.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            priority, notes, isPrivate, hidden,
                            customLists.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
                        ))
                    }, modifier = Modifier.weight(1f), enabled = dirty && !saving) {
                        if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(if (entry.entryId > 0) "Save changes" else "Add to library")
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { if (!saving) confirmDelete = false },
            title = { Text("Delete AniList entry?") },
            text = { Text("This removes this title from your AniList library. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete?.invoke()
                }, enabled = !saving) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }, enabled = !saving) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CounterControl(
    value: String,
    onValue: (String) -> Unit,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    limit: Int? = null,
    label: String = "Progress"
) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onMinus, enabled = (value.toIntOrNull() ?: 0) > 0) {
                Icon(Icons.Default.RemoveCircleOutline, "Decrease $label")
            }
            OutlinedTextField(
                value = value,
                onValueChange = { raw ->
                    val digits = raw.filter(Char::isDigit).take(6)
                    val parsed = digits.toIntOrNull()
                    onValue(if (parsed != null && limit != null) parsed.coerceAtMost(limit).toString() else digits)
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            )
            IconButton(onClick = onPlus, enabled = limit == null || (value.toIntOrNull() ?: 0) < limit) {
                Icon(Icons.Default.AddCircle, "Increase $label")
            }
        }
    }
}
