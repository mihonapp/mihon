package mihon.data.translate

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import mihon.domain.translate.model.TapToTranslateChoice
import mihon.domain.translate.repository.TapToTranslateRepository
import tachiyomi.data.Database
import tachiyomi.data.manga.MangaMapper
import tachiyomi.data.subscribeToList
import tachiyomi.domain.manga.model.Manga

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class TapToTranslateRepositoryImpl(
    private val database: Database,
) : TapToTranslateRepository {

    override suspend fun getChoice(mangaId: Long): TapToTranslateChoice {
        return database.tap_to_translateQueries
            .getByMangaId(mangaId, ::TapToTranslateChoice)
            .awaitAsOneOrNull()
            ?: TapToTranslateChoice()
    }

    override fun getChoiceAsFlow(mangaId: Long): Flow<TapToTranslateChoice> {
        return database.tap_to_translateQueries
            .getByMangaId(mangaId, ::TapToTranslateChoice)
            .subscribeToList()
            .map { it.firstOrNull() ?: TapToTranslateChoice() }
    }

    override suspend fun isEnglishManga(mangaId: Long): Boolean {
        return database.tap_to_translateQueries.isEnglishManga(mangaId).awaitAsOne()
    }

    override fun getEnglishMangaOutsideLibraryAsFlow(): Flow<List<Manga>> {
        return database.tap_to_translateQueries
            .getEnglishMangaOutsideLibrary(MangaMapper::mapManga)
            .subscribeToList()
    }

    override suspend fun setEnabled(mangaId: Long, isEnabled: Boolean) {
        database.tap_to_translateQueries.setEnabled(mangaId, isEnabled)
    }

    override suspend fun setEnglishManga(mangaId: Long, englishMangaId: Long) {
        database.tap_to_translateQueries.setEnglishManga(mangaId, englishMangaId)
    }
}
