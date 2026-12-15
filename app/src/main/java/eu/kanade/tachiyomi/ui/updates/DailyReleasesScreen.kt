package eu.kanade.tachiyomi.ui.updates

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.paging.PagingSource
import eu.kanade.tachiyomi.source.model.FilterList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import mihon.app.di.appGraph
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.interactor.GetRemoteManga

private data class DailyEntry(val manga: Manga, val sourceName: String)

@Composable
fun DailyReleasesScreen(onBack: () -> Unit) {
    val graph = LocalContext.current.appGraph
    val navigator = LocalNavigator.current
    var entries by remember { mutableStateOf(emptyList<DailyEntry>()) }
    var failures by remember { mutableStateOf(emptyList<String>()) }
    var loading by remember { mutableStateOf(true) }
    var checked by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var refresh by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    BackHandler(onBack = onBack)

    LaunchedEffect(refresh) {
        loading = true
        entries = emptyList()
        failures = emptyList()
        checked = 0
        total = 0
        message = ""
        try {
            if (graph.basePreferences.downloadedOnly.get() || graph.basePreferences.incognitoMode.get()) {
                message = "Online discovery is disabled in offline or incognito mode."
                return@LaunchedEffect
            }
            val sources = withContext(Dispatchers.IO) {
                graph.getEnabledSources.subscribe().first()
                    .filter { it.supportsLatest && !it.isStub }
                    .distinctBy { it.id }
            }
            total = sources.size
            if (sources.isEmpty()) {
                message = "Enable an installed source that supports latest updates, then refresh."
            }
            for (source in sources) {
                val result = try {
                    withTimeoutOrNull(30_000L) {
                        withContext(Dispatchers.IO) {
                            val paging = graph.getRemoteManga(source.id, GetRemoteManga.QUERY_LATEST, FilterList())
                            paging.load(PagingSource.LoadParams.Refresh<Long>(null, 25, false))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (result is PagingSource.LoadResult.Page) {
                    entries = (entries + result.data.map { DailyEntry(it, source.visualName) })
                        .distinctBy { it.manga.source to it.manga.url }
                } else {
                    failures = failures + source.visualName
                }
                checked++
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "Could not load enabled sources. Refresh to try again."
        } finally {
            loading = false
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            Text("Daily releases", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { refresh++ }) { Text("Refresh") }
        }
        Text(
            "Recent titles from enabled sources. Sources may not report exact chapter dates.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search title or source") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (loading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        Text("${entries.size} titles · $checked/$total sources checked")
        if (message.isNotEmpty()) Text(message)
        if (failures.isNotEmpty()) {
            Text("Unavailable sources: ${failures.joinToString()}", style = MaterialTheme.typography.bodySmall)
        }
        val visible = entries.filter {
            it.manga.title.contains(query, ignoreCase = true) || it.sourceName.contains(query, ignoreCase = true)
        }
        if (!loading && visible.isEmpty() && message.isEmpty()) {
            Text("No matching recent titles.")
            Button(onClick = { refresh++ }) { Text("Try again") }
        }
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(visible, key = { "${it.manga.source}:${it.manga.url}" }) { entry ->
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { navigator.push(MangaRoute(entry.manga.id, true)) }
                        .padding(vertical = 12.dp),
                ) {
                    Text(entry.manga.title, style = MaterialTheme.typography.titleMedium)
                    Text(entry.sourceName, style = MaterialTheme.typography.bodySmall)
                    if (entry.manga.favorite) Text("In library", style = MaterialTheme.typography.labelSmall)
                }
                HorizontalDivider()
            }
        }
    }
}
