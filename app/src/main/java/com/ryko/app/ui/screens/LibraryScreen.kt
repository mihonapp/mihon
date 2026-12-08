package com.ryko.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ryko.app.data.library.LibraryRepository
import com.ryko.app.data.anilist.AniListTokenStore
import com.ryko.app.data.anilist.AniListSyncRepository
import com.ryko.app.data.news.AniListAccountEntryEntity
import com.ryko.app.data.news.RykoNewsDatabase
import com.ryko.app.data.news.MediaLibraryEntity
import com.ryko.app.ui.components.RykoEmptyState
import com.ryko.app.ui.components.RykoConnectedButtonGroup
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen(onMediaClick: (String, String) -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { LibraryRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val saved by repository.observeItems().collectAsState(initial = emptyList())
    val dao = remember(context) { RykoNewsDatabase.get(context.applicationContext).newsDao() }
    val remote by dao.observeAniListAccountEntries().collectAsState(initial = emptyList())
    var editingEntry by remember { mutableStateOf<AniListAccountEntryEntity?>(null) }
    var editError by remember { mutableStateOf<String?>(null) }
    var selectedStatus by rememberSaveable { mutableStateOf("All") }
    var selectedType by rememberSaveable { mutableStateOf("All") }
    var selectedCustomList by rememberSaveable { mutableStateOf("All lists") }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    var syncing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val token = AniListTokenStore.read(context)
        if (!token.isNullOrBlank()) {
            syncing = true
            try {
                val viewer = com.ryko.app.data.anilist.AniListAccountApi.viewer(token)
                AniListSyncRepository(context).sync(token, viewer.id)
                syncMessage = "Synced with AniList"
            } catch (failure: Exception) {
                syncMessage = failure.message ?: "AniList refresh failed"
            } finally {
                syncing = false
            }
        }
    }

    val availableCustomLists = remember(remote) {
        remote.filterNot { it.isPrivate }.flatMap { entry ->
            runCatching {
                val json = org.json.JSONArray(entry.customListsJson)
                (0 until json.length()).map { json.optString(it).trim() }.filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
        }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }
    }
    val visible = saved.filter { item ->
        selectedCustomList == "All lists" &&
            (selectedStatus == "All" || item.status == selectedStatus) &&
            (selectedType == "All" || item.mediaType.equals(if (selectedType == "Anime") "ANIME" else "MANGA", true))
    }
    fun remoteStatus(entry: AniListAccountEntryEntity): String = when (entry.status) {
        "CURRENT" -> if (entry.mediaType == "MANGA") "Reading" else "Watching"
        "PLANNING" -> "Planning"
        "COMPLETED" -> "Completed"
        "PAUSED" -> "Paused"
        "DROPPED" -> "Dropped"
        "REPEATING" -> "Repeating"
        else -> entry.status
    }
    val visibleRemote = remote.filter { entry ->
        !entry.isPrivate &&
            (selectedStatus == "All" || remoteStatus(entry) == selectedStatus) &&
            (selectedType == "All" || entry.mediaType.equals(if (selectedType == "Anime") "ANIME" else "MANGA", true)) &&
            (selectedCustomList == "All lists" || runCatching {
                val json = org.json.JSONArray(entry.customListsJson)
                (0 until json.length()).any { json.optString(it).equals(selectedCustomList, ignoreCase = true) }
            }.getOrDefault(false))
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("My Library", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text("${saved.size + remote.count { !it.isPrivate }} titles • ${remote.count { !it.isPrivate }} synced from AniList", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Filled.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        RykoConnectedButtonGroup(
            options = listOf("All", "Anime", "Manga"),
            selected = selectedType,
            onSelect = { selectedType = it },
            modifier = Modifier.fillMaxWidth(),
        )
        if (availableCustomLists.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = selectedCustomList == "All lists", onClick = { selectedCustomList = "All lists" }, label = { Text("All lists") })
                availableCustomLists.forEach { listName ->
                    FilterChip(selected = selectedCustomList.equals(listName, true), onClick = { selectedCustomList = if (selectedCustomList.equals(listName, true)) "All lists" else listName }, label = { Text(listName) })
                }
            }
        }
        RykoConnectedButtonGroup(
            options = listOf("All", "Watching", "Reading", "Completed", "Planning", "Paused", "Dropped", "Repeating"),
            selected = selectedStatus,
            onSelect = { selectedStatus = it },
            modifier = Modifier.fillMaxWidth(),
        )
        if (syncing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        syncMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
        editError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (visible.isEmpty() && visibleRemote.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                RykoEmptyState(
                    title = if (saved.isEmpty() && remote.isEmpty()) "Your library is empty" else "Nothing in this section",
                    description = if (saved.isEmpty()) "Save anime and manga from a title's details page." else "Try another status or content type.",
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(visible, key = { it.mediaId }) { item ->
                    LibraryRow(
                        item = item,
                        onClick = { onMediaClick(if (item.mediaType.equals("ANIME", true)) "anime" else "manga", item.mediaId.toString()) },
                    )
                }
                items(visibleRemote, key = { "anilist-${it.mediaType}-${it.mediaId}" }) { entry ->
                    AniListLibraryRow(
                        entry = entry,
                        displayStatus = remoteStatus(entry),
                        onEdit = { editingEntry = entry; editError = null },
                        onRemove = {
                            scope.launch {
                                val token = AniListTokenStore.read(context)
                                if (token.isNullOrBlank()) {
                                    editError = "Connect AniList again before removing entries."
                                } else {
                                    runCatching {
                                        AniListSyncRepository(context).deleteEntry(token, entry.mediaId, entry.mediaType)
                                    }.onSuccess { editError = null }
                                        .onFailure { editError = it.message ?: "Could not remove AniList entry." }
                                }
                            }
                        },
                        onClick = { onMediaClick(if (entry.mediaType == "ANIME") "anime" else "manga", entry.mediaId.toString()) }
                    )
                }
            }
        }
    }
    editingEntry?.let { entry ->
        AniListEntryEditorDialog(
            entry = entry,
            availableCustomLists = availableCustomLists,
            onDismiss = { editingEntry = null },
            onSave = { values ->
                scope.launch {
                    val token = AniListTokenStore.read(context)
                    if (token.isNullOrBlank()) {
                        editError = "Connect AniList again before editing entries."
                    } else {
                        runCatching {
                            AniListSyncRepository(context).saveEntry(
                                token, entry, values.status, values.score, values.progress,
                                values.progressVolumes, values.repeat, values.priority,
                                values.isPrivate, values.notes, values.hiddenFromStatusLists,
                                values.customLists
                            )
                        }.onSuccess {
                            editingEntry = null
                            editError = null
                        }.onFailure {
                            editError = it.message ?: "Could not update this AniList entry."
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun AniListLibraryRow(
    entry: AniListAccountEntryEntity,
    displayStatus: String,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(onClick = onClick, shape = RoundedCornerShape(14.dp)) {
                AsyncImage(entry.cover, entry.title, Modifier.size(76.dp, 104.dp), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (entry.mediaType == "ANIME") "Anime" else "Manga",
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                Text(displayStatus, style = MaterialTheme.typography.labelMedium)
                Text(
                    if (entry.mediaType == "ANIME") "Progress: ${entry.progress} • Score: ${entry.score}"
                    else "Chapters: ${entry.progress} • Volumes: ${entry.progressVolumes} • Score: ${entry.score}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onEdit) { Text("Edit") }
                    TextButton(onClick = onRemove) { Text("Remove") }
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(
    item: MediaLibraryEntity,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (item.cover.isNotBlank()) AsyncImage(item.cover, item.title,
                Modifier.size(76.dp, 104.dp), contentScale = ContentScale.Crop)
            else Box(Modifier.size(76.dp, 104.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center) { Text("RYKO", fontWeight = FontWeight.Black) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (item.mediaType.equals("ANIME", true)) "Anime" else "Manga",
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(item.status, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
                Text("Legacy local item • not synced", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
