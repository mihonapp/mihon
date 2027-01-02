package mihon.feature.translate

import androidx.lifecycle.viewModelScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import mihon.core.metro.AppCoroutineScope
import mihon.domain.translate.interactor.ChooseEnglishManga
import mihon.domain.translate.model.isEnglishLanguage
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.legacyLang
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.isLocal

/** Searches the sources that can have the English version of an entry. */
@AssistedInject
class EnglishSearchViewModel(
    @Assisted private val mangaId: Long,
    @AppCoroutineScope private val appScope: CoroutineScope,
    private val sourcePreferences: SourcePreferences,
    private val sourceManager: SourceManager,
    extensionManager: ExtensionManager,
    networkToLocalManga: NetworkToLocalManga,
    private val getManga: GetManga,
    private val chooseEnglishManga: ChooseEnglishManga,
) : SearchViewModel(
    sourcePreferences = sourcePreferences,
    sourceManager = sourceManager,
    extensionManager = extensionManager,
    networkToLocalManga = networkToLocalManga,
    getManga = getManga,
    preferences = sourcePreferences,
) {
    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(mangaId: Long): EnglishSearchViewModel
    }

    init {
        viewModelScope.launch {
            val manga = getManga.await(mangaId) ?: return@launch
            updateState { it.copy(from = manga, searchQuery = manga.title) }
            search()
        }
    }

    // Unlike other searches this includes English sources when only other languages are enabled
    override suspend fun getEnabledSources(): List<Source> {
        val disabledSources = sourcePreferences.disabledSources.get()
        return sourceManager.getAll()
            .filter { it.isLocal() || it.legacyLang == "all" || isEnglishLanguage(it.legacyLang) }
            .filter { "${it.id}" !in disabledSources }
            .sortedWith(compareBy({ "${it.id}" !in pinnedSources }, { it.name.lowercase() }))
    }

    fun chooseEnglishManga(englishManga: Manga) {
        val manga = state.value.from ?: return
        appScope.launch { chooseEnglishManga.await(manga, englishManga) }
    }
}
