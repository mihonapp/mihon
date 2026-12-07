package mihon.desktop.ui.reader

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.manga.lastChapterPreference
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.manga.model.Manga
import kotlin.time.Instant

data class ReaderSessionContext(
    val manga: Manga,
    val chapter: Chapter,
    val orderedChapters: List<Chapter>,
    val previousChapter: Chapter?,
    val nextChapter: Chapter?,
)

class ReaderProgressTracker(
    private val container: DesktopAppContainer,
    private val mangaId: Long,
    private val chapterId: Long,
) {
    private var sessionStartMillis: Long = System.currentTimeMillis()
    private var currentChapter: Chapter? = null

    suspend fun loadContext(): ReaderSessionContext = withContext(Dispatchers.IO) {
        val manga = container.mangaRepository.getMangaById(mangaId)
        val orderedChapters = container.getChaptersByMangaId.await(mangaId)
            .sortedWith(
                compareByDescending<Chapter> { it.sourceOrder }
                    .thenBy { it.chapterNumber }
                    .thenBy { it.id },
            )

        val chapterIndex = orderedChapters.indexOfFirst { it.id == chapterId }
        val chapter = if (chapterIndex >= 0) {
            orderedChapters[chapterIndex]
        } else {
            container.chapterRepository.getChapterById(chapterId)
                ?: throw IllegalStateException("Capítulo #$chapterId não encontrado.")
        }

        currentChapter = chapter
        sessionStartMillis = System.currentTimeMillis()
        lastChapterPreference(container.preferenceStore, mangaId).set(chapter.id)

        ReaderSessionContext(
            manga = manga,
            chapter = chapter,
            orderedChapters = orderedChapters,
            previousChapter = orderedChapters.getOrNull(chapterIndex - 1),
            nextChapter = orderedChapters.getOrNull(chapterIndex + 1),
        )
    }

    suspend fun onPageChanged(pageIndex: Int, totalPages: Int) = withContext(Dispatchers.IO) {
        if (totalPages <= 0) return@withContext
        val clampedPage = pageIndex.coerceIn(0, totalPages - 1)
        val reachedEnd = clampedPage >= totalPages - 1
        val alreadyRead = currentChapter?.read == true
        val markRead = alreadyRead || reachedEnd

        container.updateChapter.await(
            ChapterUpdate(chapterId) {
                lastPageRead = clampedPage
                if (markRead) {
                    read = true
                }
            },
        )

        currentChapter = currentChapter?.copy(
            read = markRead,
            lastPageRead = clampedPage,
        )

        val nowMillis = System.currentTimeMillis()
        val durationMillis = (nowMillis - sessionStartMillis).coerceAtLeast(0L)
        sessionStartMillis = nowMillis

        container.upsertHistory.await(
            HistoryUpdate(
                chapterId = chapterId,
                readAt = Instant.fromEpochMilliseconds(nowMillis),
                sessionReadDuration = durationMillis,
            ),
        )
    }
}
