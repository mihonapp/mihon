package eu.kanade.tachiyomi.ui.browse.source

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import mihon.core.navigation.LocalNavigator
import mihon.core.navigation.MangaRoute
import tachiyomi.presentation.core.screens.LoadingScreen
import eu.kanade.presentation.browse.SourceLibraryScreen as SourceLibraryScreenContent

@Composable
fun SourceLibraryScreen(sourceId: Long) {
    val navigator = LocalNavigator.current
    val viewModel = assistedMetroViewModel<SourceLibraryViewModel, SourceLibraryViewModel.Factory> {
        create(sourceId)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    if (state.isLoading) {
        LoadingScreen()
        return
    }

    SourceLibraryScreenContent(
        title = state.title,
        titles = state.titles,
        errorIds = state.errorIds,
        onClickManga = { navigator.push(MangaRoute(it)) },
        navigateUp = navigator::pop,
    )
}
