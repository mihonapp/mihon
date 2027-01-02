package mihon.domain.translate.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.translate.repository.TapToTranslateRepository
import tachiyomi.domain.manga.model.Manga

/** Sets the English version of an entry, and gets it for the chapters that are already downloaded. */
@Inject
class ChooseEnglishManga(
    private val repository: TapToTranslateRepository,
    private val downloadEnglishChapters: DownloadEnglishChapters,
) {

    suspend fun await(manga: Manga, englishManga: Manga) {
        repository.setEnglishManga(manga.id, englishManga.id)
        repository.setEnabled(manga.id, true)
        downloadEnglishChapters.await(manga)
    }
}
