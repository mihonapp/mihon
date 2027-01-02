package mihon.domain.translate.repository

import kotlinx.coroutines.flow.Flow
import mihon.domain.translate.model.TapToTranslateChoice
import tachiyomi.domain.manga.model.Manga

interface TapToTranslateRepository {

    suspend fun getChoice(mangaId: Long): TapToTranslateChoice

    fun getChoiceAsFlow(mangaId: Long): Flow<TapToTranslateChoice>

    /** Whether the entry is the English version of another one. */
    suspend fun isEnglishManga(mangaId: Long): Boolean

    fun getEnglishMangaOutsideLibraryAsFlow(): Flow<List<Manga>>

    suspend fun setEnabled(mangaId: Long, isEnabled: Boolean)

    suspend fun setEnglishManga(mangaId: Long, englishMangaId: Long)
}
