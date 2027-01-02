package tachiyomi.domain.history.model

import mihon.core.common.MangaOrdinal
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.manga.model.MangaCover
import kotlin.time.Instant

data class HistoryWithRelations(
    val id: Long,
    val chapterId: Long,
    val mangaId: Long,
    val title: String,
    val chapterVolume: MangaOrdinal?,
    val chapterNumber: MangaOrdinal?,
    val chapterLanguage: String?,
    val contentAccess: ContentAccess,
    val readAt: Instant?,
    val readDuration: Long,
    val coverData: MangaCover,
)
