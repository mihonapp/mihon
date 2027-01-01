package mihon.feature.sharelink

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager

@AssistedInject
class MangaShareLinkViewModel(
    @Assisted link: MangaShareLink,
    private val sourceManager: SourceManager,
    private val networkToLocalManga: NetworkToLocalManga,
) : ViewModel() {

    val state: StateFlow<State>
        field = MutableStateFlow<State>(State.Loading)

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(link: MangaShareLink): MangaShareLinkViewModel
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            if (sourceManager.get(link.sourceId) !is HttpSource) {
                state.update { State.SourceMissing }
                return@launch
            }

            val sharedManga = Manga.create().copy(source = link.sourceId, url = link.url, title = link.title)
            val manga = networkToLocalManga(sharedManga)
            state.update { State.Result(manga.id) }
        }
    }

    sealed interface State {
        @Immutable
        data object Loading : State

        @Immutable
        data object SourceMissing : State

        @Immutable
        data class Result(val mangaId: Long) : State
    }
}
