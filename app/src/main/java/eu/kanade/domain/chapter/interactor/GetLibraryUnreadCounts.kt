package eu.kanade.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.data.download.DownloadManager
import kotlinx.coroutines.flow.Flow
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.library.model.LibraryManga
import kotlin.time.Clock

/** Unread counts by entry id that include downloaded locked chapters, since those can still be read. */
@Inject
class GetLibraryUnreadCounts(
    private val repository: ChapterRepository,
    private val downloadManager: DownloadManager,
) {

    suspend fun await(libraryManga: List<LibraryManga>): Map<Long, Long> {
        return count(libraryManga, repository.getLockedUnreadLibraryChapters())
    }

    /** The unread chapters of library entries that are locked, or were when their schedule had not passed. */
    fun subscribeLockedUnreadChapters(): Flow<List<Chapter>> {
        return repository.getLockedUnreadLibraryChaptersAsFlow()
    }

    fun count(libraryManga: List<LibraryManga>, lockedUnreadChapters: List<Chapter>): Map<Long, Long> {
        val now = Clock.System.now()
        val lockedUnreadChaptersByManga = lockedUnreadChapters.groupBy { it.mangaId }
        return libraryManga.associate { manga ->
            val downloadedLockedCount = lockedUnreadChaptersByManga[manga.id].orEmpty().count { chapter ->
                chapter.contentAccess.isLockedAt(now) &&
                    downloadManager.isChapterDownloaded(
                        chapter.name,
                        chapter.scanlator,
                        chapter.url,
                        manga.manga.title,
                        manga.manga.source,
                    )
            }
            manga.id to manga.unreadCount + downloadedLockedCount
        }
    }
}
