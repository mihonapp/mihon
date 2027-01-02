package tachiyomi.data.history

import mihon.core.common.MangaOrdinal
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.history.model.History
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.manga.model.MangaCover
import kotlin.time.Instant

object HistoryMapper {
    fun mapHistory(
        id: Long,
        chapterId: Long,
        readAt: Instant?,
        readDuration: Long,
    ): History = History(
        id = id,
        chapterId = chapterId,
        readAt = readAt,
        readDuration = readDuration,
    )

    fun mapHistoryWithRelations(
        historyId: Long,
        mangaId: Long,
        chapterId: Long,
        title: String,
        thumbnailUrl: String?,
        sourceId: Long,
        isFavorite: Boolean,
        coverLastModified: Instant?,
        chapterVolume: MangaOrdinal?,
        chapterNumber: MangaOrdinal?,
        chapterLanguage: String?,
        mangaLanguage: String?,
        contentAccess: Long,
        unlockAt: Instant?,
        readAt: Instant?,
        readDuration: Long,
    ): HistoryWithRelations = HistoryWithRelations(
        id = historyId,
        chapterId = chapterId,
        mangaId = mangaId,
        title = title,
        chapterVolume = chapterVolume,
        chapterNumber = chapterNumber,
        chapterLanguage = chapterLanguage.takeIf { it != mangaLanguage },
        contentAccess = ContentAccess.of(contentAccess.toInt(), unlockAt),
        readAt = readAt,
        readDuration = readDuration,
        coverData = MangaCover(
            mangaId = mangaId,
            sourceId = sourceId,
            isMangaFavorite = isFavorite,
            url = thumbnailUrl,
            lastModified = coverLastModified,
        ),
    )
}
