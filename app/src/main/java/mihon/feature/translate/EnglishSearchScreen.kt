package mihon.feature.translate

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.browse.MigrateSearchScreen
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute

@Composable
fun EnglishSearchScreen(mangaId: Long) {
    val navigator = LocalNavigator.current
    val viewModel =
        assistedMetroViewModel<EnglishSearchViewModel, EnglishSearchViewModel.Factory> { create(mangaId = mangaId) }
    val state by viewModel.state.collectAsState()

    MigrateSearchScreen(
        state = state,
        fromSourceId = null,
        navigateUp = navigator::pop,
        onChangeSearchQuery = viewModel::updateSearchQuery,
        onSearch = { viewModel.search() },
        getManga = { viewModel.getManga(it) },
        onChangeSearchFilter = viewModel::setSourceFilter,
        onToggleResults = viewModel::toggleFilterResults,
        onClickSource = null,
        onClickItem = {
            viewModel.chooseEnglishManga(it)
            navigator.pop()
        },
        onLongClickItem = { navigator.push(MangaRoute(it.id, true)) },
    )
}
