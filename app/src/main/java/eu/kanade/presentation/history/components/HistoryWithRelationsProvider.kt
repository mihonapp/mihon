package eu.kanade.presentation.history.components

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import mihon.core.common.MangaOrdinal
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.history.model.HistoryWithRelations
import kotlin.time.Instant

internal class HistoryWithRelationsProvider : PreviewParameterProvider<HistoryWithRelations> {

    private val simple = HistoryWithRelations(
        id = 1L,
        chapterId = 2L,
        mangaId = 3L,
        title = "Test Title",
        chapterVolume = MangaOrdinal.parse("2"),
        chapterNumber = MangaOrdinal.parse("10.2"),
        chapterLanguage = null,
        contentAccess = ContentAccess.Open,
        readAt = Instant.fromEpochMilliseconds(1697247357L),
        readDuration = 123L,
        coverData = tachiyomi.domain.manga.model.MangaCover(
            mangaId = 3L,
            sourceId = 4L,
            isMangaFavorite = false,
            url = "https://example.com/cover.png",
            lastModified = Instant.fromEpochMilliseconds(5L),
        ),
    )

    private val historyWithoutReadAt = HistoryWithRelations(
        id = 1L,
        chapterId = 2L,
        mangaId = 3L,
        title = "Test Title",
        chapterVolume = MangaOrdinal.parse("2"),
        chapterNumber = MangaOrdinal.parse("10.2"),
        chapterLanguage = null,
        contentAccess = ContentAccess.Open,
        readAt = null,
        readDuration = 123L,
        coverData = tachiyomi.domain.manga.model.MangaCover(
            mangaId = 3L,
            sourceId = 4L,
            isMangaFavorite = false,
            url = "https://example.com/cover.png",
            lastModified = Instant.fromEpochMilliseconds(5L),
        ),
    )

    private val historyWithoutChapterNumber = HistoryWithRelations(
        id = 1L,
        chapterId = 2L,
        mangaId = 3L,
        title = "Test Title",
        chapterVolume = null,
        chapterNumber = null,
        chapterLanguage = "en",
        contentAccess = ContentAccess.Locked,
        readAt = Instant.fromEpochMilliseconds(1697247357L),
        readDuration = 123L,
        coverData = tachiyomi.domain.manga.model.MangaCover(
            mangaId = 3L,
            sourceId = 4L,
            isMangaFavorite = false,
            url = "https://example.com/cover.png",
            lastModified = Instant.fromEpochMilliseconds(5L),
        ),
    )

    override val values: Sequence<HistoryWithRelations>
        get() = sequenceOf(simple, historyWithoutReadAt, historyWithoutChapterNumber)
}
