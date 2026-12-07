package com.ryko.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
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
import com.ryko.app.data.news.MediaLibraryEntity
import com.ryko.app.ui.components.RykoConnectedButtonGroup
import com.ryko.app.ui.components.RykoEmptyState
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(onMediaClick: (String, String) -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { LibraryRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val saved by repository.observeItems().collectAsState(initial = emptyList())
    var selectedStatus by rememberSaveable { mutableStateOf("All") }
    var selectedType by rememberSaveable { mutableStateOf("All") }
    var menuItemId by remember { mutableStateOf<Int?>(null) }

    val visible = saved.filter { item ->
        (selectedStatus == "All" || item.status == selectedStatus) &&
            (selectedType == "All" || item.mediaType.equals(if (selectedType == "Anime") "ANIME" else "MANGA", true))
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("My Library", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text("${saved.size} saved titles", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Filled.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        RykoConnectedButtonGroup(
            options = listOf("All", "Watching", "Completed", "Planning", "Dropped"),
            selected = selectedStatus,
            onSelect = { selectedStatus = it },
        )
        RykoConnectedButtonGroup(
            options = listOf("All", "Anime", "Manga"),
            selected = selectedType,
            onSelect = { selectedType = it },
        )
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                RykoEmptyState(
                    title = if (saved.isEmpty()) "Your library is empty" else "Nothing in this section",
                    description = if (saved.isEmpty()) "Save anime and manga from a title's details page." else "Try another status or content type.",
                )
            }
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(visible, key = { it.mediaId }) { item ->
                    LibraryRow(
                        item = item,
                        menuExpanded = menuItemId == item.mediaId,
                        onMenu = { menuItemId = item.mediaId },
                        onDismissMenu = { menuItemId = null },
                        onStatus = { status ->
                            scope.launch { repository.updateStatus(item.mediaId, status) }
                            menuItemId = null
                        },
                        onRemove = {
                            scope.launch { repository.remove(item.mediaId) }
                            menuItemId = null
                        },
                        onClick = { onMediaClick(if (item.mediaType.equals("ANIME", true)) "anime" else "manga", item.mediaId.toString()) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryRow(
    item: MediaLibraryEntity,
    menuExpanded: Boolean,
    onMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onStatus: (String) -> Unit,
    onRemove: () -> Unit,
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
                if (item.isFavourite) Text("Favourite", color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.labelSmall)
            }
            Box {
                IconButton(onClick = onMenu) { Icon(Icons.Filled.MoreVert, contentDescription = "Library options") }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = onDismissMenu) {
                    listOf("Watching", "Completed", "Planning", "Dropped").forEach { status ->
                        DropdownMenuItem(text = { Text("Set $status") }, onClick = { onStatus(status) })
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Remove from library") }, onClick = onRemove)
                }
            }
        }
    }
}
