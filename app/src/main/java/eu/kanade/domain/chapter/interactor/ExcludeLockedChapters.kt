package eu.kanade.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.download.DownloadManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.reemitOnUnlock
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.library.model.LibraryManga

@Inject
class ExcludeLockedChapters(
    private val chapterRepository: ChapterRepository,
    private val downloadManager: DownloadManager,
) {

    suspend fun await(library: List<LibraryManga>): List<LibraryManga> {
        return exclude(library, chapterRepository.getLockedUnreadLibraryChaptersAsFlow().first())
    }

    fun subscribe(): Flow<List<Chapter>> {
        return chapterRepository.getLockedUnreadLibraryChaptersAsFlow().reemitOnUnlock()
    }

    fun exclude(library: List<LibraryManga>, lockedChapters: List<Chapter>): List<LibraryManga> {
        if (lockedChapters.isEmpty()) return library
        val lockedChaptersByManga = lockedChapters.groupBy { it.mangaId }
        return library.map { entry ->
            val chapters = lockedChaptersByManga[entry.id] ?: return@map entry
            val lockedCount = chapters.count { !downloadManager.isChapterReadable(it, entry.manga) }
            entry.copy(lockedUnreadCount = lockedCount.toLong())
        }
    }
}
