package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import ca.mpreg.imagedecoder.ImageDecoder
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.loader.PageLoader
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The English version of a chapter, whose pages can be numbered differently.
 *
 * @param findLoader looks for the chapter once a page needs it, and returns null if there is none.
 */
class EnglishChapter(private val findLoader: suspend () -> PageLoader?) {

    private val mutex = Mutex()
    private var pages: List<ReaderPage>? = null
    private val thumbnails = mutableMapOf<ReaderPage, PageThumbnail>()

    @Volatile
    private var loader: PageLoader? = null

    @Volatile
    private var isRecycled = false

    // Extra pages are mostly at the start, so what held for the last page likely holds for the next
    private var lastShift = 0

    /** Finds the page with the same art as the one at [index], which looks like [thumbnail]. */
    suspend fun findPage(index: Int, thumbnail: PageThumbnail): EnglishPage? = mutex.withLock {
        try {
            findLoadedPage(index, thumbnail)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Looked for again the next time, as it can be downloaded by then
            loader?.recycle()
            loader = null
            pages = null
            thumbnails.clear()
            throw e
        }
    }

    private suspend fun findLoadedPage(index: Int, thumbnail: PageThumbnail): EnglishPage? {
        val pages = pages ?: loadPages().also { pages = it }
        // One after another is slow online, and most of them are needed anyway
        shiftsToTry().take(PAGES_AT_ONCE)
            .mapNotNull { pages.getOrNull(index + it) }
            .filter { it.status == Page.State.Queue }
            .forEach { loader!!.loadPage(it) }
        for (shift in shiftsToTry()) {
            val page = pages.getOrNull(index + shift) ?: continue
            val pageThumbnail = thumbnails.getOrPut(page) { decode(page).thumbnail() }
            val alignment = thumbnail.align(pageThumbnail)
            if (alignment.score >= MIN_SCORE) {
                lastShift = shift
                return EnglishPage(decode(page), alignment)
            }
        }
        return null
    }

    fun recycle() {
        isRecycled = true
        loader?.recycle()
    }

    private suspend fun loadPages(): List<ReaderPage> {
        val newLoader = loader ?: findLoader() ?: return emptyList()
        loader = newLoader
        // The reader can leave the chapter while it's being looked for
        if (isRecycled) {
            newLoader.recycle()
            return emptyList()
        }
        return newLoader.getPages()
    }

    private fun shiftsToTry() = (0..MAX_SHIFT).flatMap { listOf(lastShift + it, lastShift - it) }.distinct()

    private suspend fun decode(page: ReaderPage): PageBitmap {
        if (page.status != Page.State.Ready) {
            loader!!.loadPage(page)
            val state = page.statusFlow.first { it == Page.State.Ready || it is Page.State.Error }
            if (state is Page.State.Error) throw state.error
        }
        return ImageDecoder.open(page.stream!!()).use(PageBitmap::decode)
    }
}

class EnglishPage(val image: PageBitmap, val alignment: PageAlignment)

private const val MAX_SHIFT = 6
private const val PAGES_AT_ONCE = 7

// The same page in two scans scores above 0.65, and different pages stay below 0.5
private const val MIN_SCORE = 0.58f
