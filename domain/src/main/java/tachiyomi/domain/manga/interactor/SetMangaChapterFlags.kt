package tachiyomi.domain.manga.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository

@Inject
class SetMangaChapterFlags(
    private val mangaRepository: MangaRepository,
) {

    @IgnorableReturnValue
    suspend fun awaitSetDownloadedFilter(manga: Manga, flag: Long): Boolean {
        return mangaRepository.update(
            MangaUpdate(manga.id) {
                chapterFlags = manga.chapterFlags.setFlag(flag, Manga.CHAPTER_DOWNLOADED_MASK)
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitSetUnreadFilter(manga: Manga, flag: Long): Boolean {
        return mangaRepository.update(
            MangaUpdate(manga.id) {
                chapterFlags = manga.chapterFlags.setFlag(flag, Manga.CHAPTER_UNREAD_MASK)
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitSetBookmarkFilter(manga: Manga, flag: Long): Boolean {
        return mangaRepository.update(
            MangaUpdate(manga.id) {
                chapterFlags = manga.chapterFlags.setFlag(flag, Manga.CHAPTER_BOOKMARKED_MASK)
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitSetLockedFilter(manga: Manga, flag: Long): Boolean {
        return mangaRepository.update(
            MangaUpdate(manga.id) {
                chapterFlags = manga.chapterFlags.setFlag(flag, Manga.CHAPTER_LOCKED_MASK)
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitSetDisplayMode(manga: Manga, flag: Long): Boolean {
        return mangaRepository.update(
            MangaUpdate(manga.id) {
                chapterFlags = manga.chapterFlags.setFlag(flag, Manga.CHAPTER_DISPLAY_MASK)
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitSetChapterThumbnail(manga: Manga, flag: Long): Boolean {
        return mangaRepository.update(
            MangaUpdate(manga.id) {
                chapterFlags = manga.chapterFlags.setFlag(flag, Manga.CHAPTER_HIDE_THUMBNAIL_MASK)
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitSetChapterStats(manga: Manga, flag: Long): Boolean {
        return mangaRepository.update(
            MangaUpdate(manga.id) {
                chapterFlags = manga.chapterFlags.setFlag(flag, Manga.CHAPTER_STATS_MASK)
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitSetSortingModeOrFlipOrder(manga: Manga, flag: Long): Boolean {
        val newFlags = manga.chapterFlags.let {
            if (manga.sorting == flag) {
                // Just flip the order
                val orderFlag = if (manga.sortDescending()) {
                    Manga.CHAPTER_SORT_ASC
                } else {
                    Manga.CHAPTER_SORT_DESC
                }
                it.setFlag(orderFlag, Manga.CHAPTER_SORT_DIR_MASK)
            } else {
                // Set new flag with ascending order
                it
                    .setFlag(flag, Manga.CHAPTER_SORTING_MASK)
                    .setFlag(Manga.CHAPTER_SORT_ASC, Manga.CHAPTER_SORT_DIR_MASK)
            }
        }
        return mangaRepository.update(
            MangaUpdate(manga.id) {
                chapterFlags = newFlags
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitSetAllFlags(
        mangaIds: List<Long>,
        unreadFilter: Long,
        downloadedFilter: Long,
        bookmarkedFilter: Long,
        lockedFilter: Long,
        sortingMode: Long,
        sortingDirection: Long,
        displayMode: Long,
        hideChapterThumbnail: Long,
        showChapterStats: Long,
    ): Boolean {
        val flags = 0L.setFlag(unreadFilter, Manga.CHAPTER_UNREAD_MASK)
            .setFlag(downloadedFilter, Manga.CHAPTER_DOWNLOADED_MASK)
            .setFlag(bookmarkedFilter, Manga.CHAPTER_BOOKMARKED_MASK)
            .setFlag(lockedFilter, Manga.CHAPTER_LOCKED_MASK)
            .setFlag(sortingMode, Manga.CHAPTER_SORTING_MASK)
            .setFlag(sortingDirection, Manga.CHAPTER_SORT_DIR_MASK)
            .setFlag(displayMode, Manga.CHAPTER_DISPLAY_MASK)
            .setFlag(hideChapterThumbnail, Manga.CHAPTER_HIDE_THUMBNAIL_MASK)
            .setFlag(showChapterStats, Manga.CHAPTER_STATS_MASK)
        return mangaRepository.updateAll(mangaIds.map { MangaUpdate(it) { chapterFlags = flags } })
    }

    private fun Long.setFlag(flag: Long, mask: Long): Long {
        return this and mask.inv() or (flag and mask)
    }
}
