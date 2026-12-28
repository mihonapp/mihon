package tachiyomi.data.history

import tachiyomi.domain.chapter.model.toChapterNumber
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
        chapterNumber: String?,
        readAt: Instant?,
        readDuration: Long,
        author: String? = null,
        artist: String? = null,
        tags: List<String>? = null,
        scanlators: List<String> = emptyList(),
        totalReadDuration: Long = readDuration,
    ): HistoryWithRelations = HistoryWithRelations(
        id = historyId,
        chapterId = chapterId,
        mangaId = mangaId,
        title = title,
        chapterNumber = chapterNumber.toChapterNumber(),
        readAt = readAt,
        readDuration = readDuration,
        coverData = MangaCover(
            mangaId = mangaId,
            sourceId = sourceId,
            isMangaFavorite = isFavorite,
            url = thumbnailUrl,
            lastModified = coverLastModified,
        ),
        author = author,
        artist = artist,
        tags = tags.orEmpty(),
        scanlators = scanlators,
        totalReadDuration = totalReadDuration,
    )
}
