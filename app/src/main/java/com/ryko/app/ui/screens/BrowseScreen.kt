package com.ryko.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ryko.app.data.anilist.AniListClient
import com.ryko.app.data.anilist.AniMedia
import com.ryko.app.data.anilist.MangaTypeClassifier
import com.ryko.app.data.anilist.MangaType
import com.ryko.app.data.anilist.MangaTypeClassification
import com.ryko.app.data.anilist.MangaClassificationStatus
import com.ryko.app.ui.components.RykoEmptyState
import com.ryko.app.ui.components.RykoLoadingState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun BrowseScreen(focusSearch: Boolean, initialType: String, onMediaClick: (String, String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var selectedType by rememberSaveable(initialType) { mutableStateOf(initialType) }
    var selectedSort by rememberSaveable { mutableStateOf("Trending") }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<AniMedia>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var forceClassificationRefresh by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val mangaTypeClassifier = remember(context) { MangaTypeClassifier(context.applicationContext) }
    var mangaTypes by remember { mutableStateOf<Map<Int, MangaTypeClassification>>(emptyMap()) }
    var classifyingTypes by remember { mutableStateOf(false) }
    val types = listOf("All", "Anime", "Manga", "Manhwa", "Manhua")
    val sortValues = listOf("Trending", "Popularity", "Recently Updated")

    LaunchedEffect(focusSearch) {
        if (focusSearch) { focusRequester.requestFocus(); keyboard?.show() }
    }
    LaunchedEffect(query, selectedType, selectedSort, retry) {
        delay(if (query.isBlank()) 0 else 450)
        loading = true
        error = null
        try {
            val apiType = when (selectedType) { "Anime" -> "ANIME"; "All" -> null; else -> "MANGA" }
            val sort = when (selectedSort) {
                "Popularity" -> "POPULARITY_DESC"
                "Recently Updated" -> "UPDATED_AT_DESC"
                else -> "TRENDING_DESC"
            }
            results = if (query.isBlank()) {
                if (apiType == null) {
                    (AniListClient.discover("ANIME", sort, forceRefresh = retry > 0) +
                        AniListClient.discover("MANGA", sort, forceRefresh = retry > 0)).distinctBy { it.id }
                } else AniListClient.discover(apiType, sort, forceRefresh = retry > 0)
            } else AniListClient.search(apiType, query, forceRefresh = retry > 0)
        } catch (e: Exception) {
            error = e.message ?: "Unable to search AniList."
            results = emptyList()
        } finally { loading = false }
    }

    LaunchedEffect(results, selectedType, retry) {
        val forceTypeRefresh = forceClassificationRefresh
        forceClassificationRefresh = false
        if (selectedType !in listOf("Manga", "Manhwa", "Manhua")) {
            classifyingTypes = false
        } else {
            val mangaResults = results.filter { it.type.equals("MANGA", ignoreCase = true) }
            val pageIds = mangaResults.map { it.id }.toSet()
            mangaTypes = mangaTypes.filterKeys { it in pageIds }
            classifyingTypes = mangaResults.any { it.id !in mangaTypes }
            try {
                mangaTypeClassifier.classifyAll(
                    media = mangaResults,
                    forceRefresh = retry > 0
                ) { mediaId, classification ->
                    mangaTypes = mangaTypes + (mediaId to classification)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Individual source failures are recorded by the classifier; keep Browse usable.
            }
            classifyingTypes = false
        }
    }

    val visibleResults = when (selectedType) {
        "Manga" -> results.filter { mangaTypes[it.id]?.type == MangaType.MANGA }
        "Manhwa" -> results.filter { mangaTypes[it.id]?.type == MangaType.MANHWA }
        "Manhua" -> results.filter { mangaTypes[it.id]?.type == MangaType.MANHUA }
        else -> results
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Explore", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text("Find your next favourite", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { forceClassificationRefresh = true; retry++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh catalogue") }
        }
        OutlinedTextField(value = query, onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            shape = RoundedCornerShape(24.dp), placeholder = { Text("Search anime, manga, manhwa…") },
            singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            types.forEach { type ->
                FilterChip(selected = selectedType == type, onClick = { selectedType = type },
                    label = { Text(type, maxLines = 1) })
            }
        }
        Text(
            "Manga, Manhwa and Manhua filters use explicit type fields from linked catalogues. Unverified or conflicting records are excluded.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(if (query.isBlank()) "Discover catalogue" else "Search results",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Box {
                TextButton(onClick = { sortMenuExpanded = true }, enabled = query.isBlank()) {
                    Text(if (query.isBlank()) selectedSort else "Best match")
                    Icon(Icons.Filled.Sort, contentDescription = null)
                }
                DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                    sortValues.forEach { option ->
                        DropdownMenuItem(text = { Text(option) },
                            onClick = { selectedSort = option; sortMenuExpanded = false },
                            leadingIcon = { if (selectedSort == option) Icon(Icons.Filled.Sort, contentDescription = null) })
                    }
                }
            }
        }
        when {
            loading && results.isEmpty() -> RykoLoadingState("Loading catalogue", Modifier.weight(1f))
            error != null && results.isEmpty() -> RykoEmptyState("Catalogue unavailable", error.orEmpty(), Modifier.weight(1f)) {
                Button(onClick = { retry++ }) { Text("Retry") }
            }
            classifyingTypes && visibleResults.isEmpty() && selectedType in listOf("Manga", "Manhwa", "Manhua") ->
                RykoLoadingState("Verifying linked catalogue records", Modifier.weight(1f))
            visibleResults.isEmpty() -> RykoEmptyState(
                "No titles found",
                if (selectedType in listOf("Manga", "Manhwa", "Manhua"))
                    "No titles have a supported $selectedType classification on this result page. Uncertain titles remain available under All."
                else "Try another title or content filter.",
                Modifier.weight(1f)
            )
            else -> LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(items = visibleResults, key = { media -> "${media.type}-${media.id}" }) { media ->
                    Card(onClick = { onMediaClick(if (media.type == "ANIME") "anime" else "manga", media.id.toString()) },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(13.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            if (media.cover.isNotBlank()) AsyncImage(media.cover, media.title,
                                Modifier.size(82.dp, 112.dp), contentScale = ContentScale.Crop)
                            else Box(Modifier.size(82.dp, 112.dp).background(Brush.linearGradient(listOf(
                                MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer))),
                                contentAlignment = Alignment.Center) { Text("RYKO", fontWeight = FontWeight.Black) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(media.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                val classification = mangaTypes[media.id]
                                val typeLabel = when {
                                    media.type == "ANIME" -> "ANIME • ${media.format}"
                                    classification == null -> "CHECKING TYPE"
                                    classification.status == MangaClassificationStatus.REVIEW -> "TYPE REVIEW"
                                    classification.status == MangaClassificationStatus.UNAVAILABLE -> "TYPE CHECK LATER"
                                    classification.type == MangaType.UNKNOWN -> "TYPE UNVERIFIED"
                                    else -> classification.type.name
                                }
                                Text(
                                    typeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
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
