package tachiyomi.domain.history.model

import tachiyomi.domain.manga.model.MangaCover
import kotlin.time.Instant

data class HistoryWithRelations(
    val id: Long,
    val chapterId: Long,
    val mangaId: Long,
    val title: String,
    val chapterNumber: Double,
    val readAt: Instant?,
    val readDuration: Long,
    val coverData: MangaCover,
    val author: String? = null,
    val artist: String? = null,
    val tags: List<String> = emptyList(),
    val scanlators: List<String> = emptyList(),
    /** Of all chapters, unlike [readDuration]. */
    val totalReadDuration: Long = readDuration,
)
