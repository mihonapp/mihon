package eu.kanade.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tachiyomi.domain.chapter.repository.ChapterRepository

@Inject
class GetAvailableLanguages(
    private val repository: ChapterRepository,
) {

    fun subscribe(mangaId: Long): Flow<Set<String>> {
        return repository.getLanguagesByMangaIdAsFlow(mangaId)
            .map { it.toSet() }
    }
}
