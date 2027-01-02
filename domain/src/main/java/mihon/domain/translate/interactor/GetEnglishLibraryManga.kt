package mihon.domain.translate.interactor

import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import mihon.domain.translate.repository.TapToTranslateRepository
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.library.model.LibraryManga

/** Gets the English versions that aren't in the library themselves, as entries of their own category. */
@Inject
class GetEnglishLibraryManga(
    private val repository: TapToTranslateRepository,
) {

    fun subscribe(): Flow<List<LibraryManga>> {
        return repository.getEnglishMangaOutsideLibraryAsFlow().map { englishManga ->
            englishManga.map {
                LibraryManga(
                    manga = it,
                    categories = listOf(Category.TAP_TO_TRANSLATE_ID),
                    totalChapters = 0,
                    readCount = 0,
                    bookmarkCount = 0,
                    latestUpload = null,
                    chapterFetchedAt = null,
                    lastRead = null,
                )
            }
        }
    }
}
