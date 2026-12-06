package com.ryko.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.anilist.AniMedia
import kotlinx.coroutines.delay

@Composable
fun BrowseScreen(focusSearch: Boolean, initialType: String, onMediaClick: (String, String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedType by rememberSaveable(initialType) { mutableStateOf(initialType) }
    var results by remember { mutableStateOf<List<AniMedia>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var forceRefreshNext by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val types = listOf("All", "Anime", "Manga", "Manhwa", "Manhua")

    LaunchedEffect(focusSearch) {
        if (focusSearch) { focusRequester.requestFocus(); keyboard?.show() }
    }
    LaunchedEffect(query, selectedType, retry) {
        val shouldForceRefresh = forceRefreshNext
        forceRefreshNext = false
        delay(if (query.isBlank()) 0 else 450)
        loading = true
        error = null
        try {
            val apiType = when (selectedType) { "Anime" -> "ANIME"; "All" -> null; else -> "MANGA" }
            results = if (query.isBlank()) {
                if (apiType == null) {
                    (AniListClient.discover("ANIME", "TRENDING_DESC", forceRefresh = shouldForceRefresh) +
                        AniListClient.discover("MANGA", "TRENDING_DESC", forceRefresh = retry > 0)).distinctBy { media -> media.id }
                } else AniListClient.discover(apiType, "TRENDING_DESC", forceRefresh = retry > 0)
            } else AniListClient.search(apiType, query, forceRefresh = retry > 0)
        } catch (e: Exception) {
            error = e.message ?: "Unable to search AniList."
            results = emptyList()
        } finally { loading = false }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Explore", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            IconButton(onClick = { forceRefreshNext = true; retry++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh catalogue") }
        }
        OutlinedTextField(value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            shape = RoundedCornerShape(22.dp), placeholder = { Text("Search anime, manga, manhwa…") },
            singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(types.size) { index ->
                val type = types[index]
                FilterChip(selected = selectedType == type, onClick = { selectedType = type }, label = { Text(type) })
            }
        }
        when {
            loading && results.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = androidx.compose.ui.Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null && results.isEmpty() -> Column(Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("AniList catalogue unavailable", style = MaterialTheme.typography.titleMedium)
                Text(error.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { retry++ }) { Text("Retry") }
            }
            results.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Text("No titles found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(items = results, key = { media -> media.id }) { media ->
                    Card(onClick = { onMediaClick(if (media.type == "ANIME") "anime" else "manga", media.id.toString()) },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(13.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            if (media.cover.isNotBlank()) AsyncImage(media.cover, media.title,
                                Modifier.size(82.dp, 112.dp), contentScale = ContentScale.Crop)
                            else Box(Modifier.size(82.dp, 112.dp).background(Brush.linearGradient(listOf(
                                MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer))),
                                contentAlignment = androidx.compose.ui.Alignment.Center) { Text("RYKO", fontWeight = FontWeight.Black) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(media.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${media.type} • ${media.format}", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary)
                                Text("Score ${media.score}  ·  ${media.year}", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(media.status, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
