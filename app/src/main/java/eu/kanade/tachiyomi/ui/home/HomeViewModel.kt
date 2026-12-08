package eu.kanade.tachiyomi.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.binding
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.Json
import mihon.domain.discover.ContentFilterConfig
import mihon.domain.discover.HomeRecommendationsState
import mihon.domain.discover.favoriteGenresPreference
import mihon.domain.discover.hideHentaiPreference
import mihon.domain.discover.hideViolencePreference
import mihon.domain.discover.languagePriorityPreference
import mihon.domain.discover.sortedByLanguage
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.library.model.LibraryManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal

@Inject
@ViewModelKey
@ContributesIntoMap(AppScope::class, binding = binding<ViewModel>())
class HomeViewModel(
    getHistory: GetHistory,
    getLibraryManga: GetLibraryManga,
    sourceManager: SourceManager,
    preferenceStore: PreferenceStore,
    network: NetworkHelper,
    json: Json,
    private val chapterRepository: ChapterRepository,
    private val networkToLocalManga: NetworkToLocalManga,
) : ViewModel() {

    /** Null until the first read from the database, so an empty shelf isn't shown while loading. */
    val history: StateFlow<List<HistoryWithRelations>?> = getHistory.subscribe("")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val library: StateFlow<List<LibraryManga>?> = getLibraryManga.subscribe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val sources: StateFlow<List<Source>> = sourceManager.sources
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val languagePriorityPreference = languagePriorityPreference(preferenceStore)
    val hideHentaiPreference = hideHentaiPreference(preferenceStore)
    val hideViolencePreference = hideViolencePreference(preferenceStore)
    val favoriteGenresPreference = favoriteGenresPreference(preferenceStore)

    val recommendations = HomeRecommendationsState(network.client, json, viewModelScope)

    fun chapters(mangaId: Long): Flow<List<Chapter>> = flow {
        emitAll(chapterRepository.getChapterByMangaIdAsFlow(mangaId))
    }

    /** Saves a manga listed by a source so it can be opened, returning its id. */
    suspend fun saveSourceManga(sourceId: Long, manga: SManga): Long {
        return networkToLocalManga(manga.toDomainManga(sourceId)).id
    }
}

/** Installed catalogues a reader can browse, preferred languages first. */
fun browsableSources(
    sources: List<Source>,
    languagePriority: List<String>,
    contentFilter: ContentFilterConfig,
): List<CatalogueSource> {
    return sources
        .filterIsInstance<CatalogueSource>()
        .filterNot { it.isLocal() || contentFilter.shouldHideExtension(false, it.name) }
        .sortedByLanguage(languagePriority) { it.lang }
}
