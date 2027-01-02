package eu.kanade.tachiyomi.ui.reader.loader

import android.content.Context
import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.model.LockedPage
import eu.kanade.tachiyomi.ui.reader.model.ReaderChapter
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.viewer.bubble.EnglishChapter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import mihon.core.archive.archiveReader
import mihon.core.archive.epubReader
import mihon.data.cache.ChapterCache
import mihon.domain.translate.interactor.FindEnglishChapters
import mihon.domain.translate.interactor.GetTapToTranslate
import mihon.domain.translate.model.TapToTranslateScope
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format

/**
 * Loader used to retrieve the [PageLoader] for a given chapter.
 */
class ChapterLoader(
    private val context: Context,
    private val downloadManager: DownloadManager,
    private val downloadProvider: DownloadProvider,
    private val chapterCache: ChapterCache,
    private val appScope: CoroutineScope,
    private val canLoadAhead: () -> Boolean,
    private val isBeingRead: (ReaderChapter) -> Boolean,
    private val manga: Manga,
    private val source: Source,
    private val sourceManager: SourceManager,
    private val getTapToTranslate: GetTapToTranslate,
    private val findEnglishChapters: FindEnglishChapters,
) {

    /**
     * Assigns the chapter's page loader and loads the its pages. Returns immediately if the chapter
     * is already loaded. A locked chapter gets a [LockedPage] instead.
     */
    suspend fun loadChapter(chapter: ReaderChapter) {
        if (chapterIsReady(chapter)) {
            return
        }

        chapter.state = ReaderChapter.State.Loading
        withContext(Dispatchers.IO) {
            try {
                val pages = if (isLocked(chapter)) listOf(LockedPage(chapter)) else loadPages(chapter)
                chapter.state = ReaderChapter.State.Loaded(pages)
            } catch (e: Throwable) {
                chapter.state = ReaderChapter.State.Error(e)
                throw e
            }
        }
    }

    suspend fun loadLockedChapter(page: LockedPage) {
        val chapter = page.chapter
        val pages = withContext(Dispatchers.IO) { loadPages(chapter) }
        chapter.isLockIgnored = true
        chapter.state = ReaderChapter.State.Loaded(pages)
    }

    private suspend fun loadPages(chapter: ReaderChapter): List<ReaderPage> {
        logcat { "Loading pages for ${chapter.chapter.name}" }
        val loader = getPageLoader(chapter, manga, source)
        chapter.pageLoader = loader

        // If the chapter is partially read, set the starting page to the last the user read
        // otherwise use the requested page. Before getPages, which starts loading from it.
        if (!chapter.chapter.read) {
            chapter.requestedPage = chapter.chapter.lastPageRead
        }

        val pages = loader.getPages()
            .onEach { it.chapter = chapter }

        if (pages.isEmpty()) {
            throw Exception(context.stringResource(MR.strings.page_list_empty_error))
        }
        chapter.englishChapter = getEnglishChapter(chapter)
        return pages
    }

    /**
     * Checks [chapter] to be loaded based on present pages and loader in addition to state.
     */
    private fun chapterIsReady(chapter: ReaderChapter): Boolean {
        return chapter.state is ReaderChapter.State.Loaded && (chapter.pageLoader != null || chapter.state.isLocked)
    }

    private suspend fun isLocked(chapter: ReaderChapter): Boolean {
        return !chapter.isLockIgnored &&
            chapter.chapter.contentAccess.isLockedAt() &&
            !isDownloaded(chapter, manga, source)
    }

    private suspend fun isDownloaded(chapter: ReaderChapter, manga: Manga, source: Source): Boolean {
        val dbChapter = chapter.chapter
        return downloadManager.isChapterDownloadedOnDisk(
            dbChapter.name,
            dbChapter.scanlator,
            dbChapter.url,
            manga.title,
            source,
        )
    }

    /**
     * Returns the page loader to use for this [chapter] of [manga].
     */
    private suspend fun getPageLoader(chapter: ReaderChapter, manga: Manga, source: Source): PageLoader {
        return when {
            isDownloaded(chapter, manga, source) -> DownloadPageLoader(
                context,
                chapter,
                manga,
                source,
                downloadManager,
                downloadProvider,
            )
            source is LocalSource -> getLocalPageLoader(source.getFormat(chapter.chapter.toSChapter()))
            source is HttpSource -> HttpPageLoader(chapter, source, chapterCache, appScope, canLoadAhead) {
                isBeingRead(chapter)
            }
            source is StubSource -> error(context.stringResource(MR.strings.source_not_installed, source.toString()))
            else -> error(context.stringResource(MR.strings.loader_not_implemented_error))
        }
    }

    private fun getLocalPageLoader(format: Format): PageLoader {
        return when (format) {
            is Format.Directory -> DirectoryPageLoader(format.file)
            is Format.Archive -> ArchivePageLoader(format.file.archiveReader(context))
            is Format.Epub -> EpubPageLoader(format.file.epubReader(context))
        }
    }

    private suspend fun getEnglishChapter(chapter: ReaderChapter): EnglishChapter? {
        val isTranslated = when (getTapToTranslate.await(manga).scope) {
            TapToTranslateScope.Off -> false
            TapToTranslateScope.DownloadedChapters -> chapter.pageLoader?.isLocal == true
            TapToTranslateScope.AllChapters -> true
        }
        if (!isTranslated) return null
        return EnglishChapter {
            findEnglishChapters.await(manga, listOf(chapter.chapter))?.let { english ->
                // Loading it here too would use twice the data and slow down the download
                downloadManager.getQueuedDownloadOrNull(english.chapters.first().id)
                    ?.statusFlow
                    ?.first { it != Download.State.DOWNLOADING }
                getPageLoader(
                    chapter = ReaderChapter(english.chapters.first()),
                    manga = english.manga,
                    source = sourceManager.getOrStub(english.manga.source),
                )
            }
        }
    }
}
