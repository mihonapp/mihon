package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.GlobalSearchScreen
import eu.kanade.presentation.browse.components.LinkedSourceScanlatorDialog
import mihon.core.navigation.BrowseSourceRoute
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import mihon.domain.source.service.LinkedSourceScanlators
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.util.UUID

@Composable
fun LinkedSourceSearchScreen(mangaId: Long, title: String) {
    val sessionId = rememberSaveable { UUID.randomUUID().toString() }
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<GlobalSearchViewModel, GlobalSearchViewModel.Factory> {
        create(initialQuery = title, initialExtensionFilter = null, linkedSourceSearch = true)
    }
    val selection = assistedMetroViewModel<LinkedSourceSelectionViewModel, LinkedSourceSelectionViewModel.Factory> {
        create(mangaId = mangaId, sessionId = sessionId)
    }
    val state by viewModel.state.collectAsState()
    val manga by selection.manga.collectAsState()
    val draft by selection.draft.collectAsState()
    val pendingScanlators by selection.scanlatorSelection.collectAsState()
    val links = draft.links.orEmpty()
    LaunchedEffect(draft.applied) {
        if (draft.applied) navigator.pop()
    }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(selection) {
        selection.errors.collect { snackbar.showSnackbar(it) }
    }

    val preferences by selection.preferences.collectAsState()
    val results = state.items.filterKeys { it.id != manga?.source }
    val matches = mutableSetOf<Long>()
    if (manga != null && preferences.isNotEmpty()) {
        for ((source, result) in results) {
            val titles = (result as? SearchItemResult.Success)?.result ?: continue
            val candidate = titles.firstOrNull { it.title.equals(title, ignoreCase = true) }
                ?: titles.firstOrNull() ?: continue
            key(source.id, candidate.url) {
                var groups by remember { mutableStateOf(emptySet<String>()) }
                LaunchedEffect(selection) { groups = selection.rankingGroups(candidate) }
                if (LinkedSourceScanlators.match(groups, preferences) != null) matches.add(source.id)
            }
        }
    }

    LinkedSourceScanlatorDialog(selection)
    GlobalSearchScreen(
        state = state.copy(items = results, matchingSourceIds = matches),
        navigateUp = navigator::pop,
        onChangeSearchQuery = viewModel::updateSearchQuery,
        onSearch = { viewModel.search() },
        onChangeSearchFilter = viewModel::setSourceFilter,
        onToggleResults = viewModel::toggleFilterResults,
        getManga = { viewModel.getManga(it) },
        onClickSource = {
            navigator.push(
                BrowseSourceRoute(it.id, state.searchQuery, linkedMangaId = mangaId, linkedSessionId = sessionId),
            )
        },
        onClickItem = selection::toggleSource,
        onLongClickItem = { navigator.push(MangaRoute(it.id, true)) },
        isSelected = { candidate -> links.any { it.sourceId == candidate.source && it.url == candidate.url } },
        selectionHint = stringResource(MR.strings.linked_sources_search_hint, title),
        snackbarHostState = snackbar,
        onApply = selection::apply,
        onClear = selection::clear,
        selectionActionsEnabled = draft.links != null && !draft.saving && pendingScanlators == null,
    )
}
