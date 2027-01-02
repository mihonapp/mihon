package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import ca.mpreg.imagedecoder.ImageDecoder
import eu.kanade.tachiyomi.ui.reader.loader.PageLoader
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The English version of a chapter, whose pages can be numbered differently.
 *
 * @param loader has to have its pages ready without loading them.
 */
class EnglishChapter(private val loader: PageLoader) {

    private val mutex = Mutex()
    private var pages: List<ReaderPage>? = null
    private val thumbnails = mutableMapOf<ReaderPage, PageThumbnail>()

    // Extra pages are mostly at the start, so what held for the last page likely holds for the next
    private var lastShift = 0

    /** Finds the page with the same art as the one at [index], which looks like [thumbnail]. */
    suspend fun findPage(index: Int, thumbnail: PageThumbnail): EnglishPage? = mutex.withLock {
        val pages = pages ?: loader.getPages().also { pages = it }
        for (shift in shiftsToTry()) {
            val page = pages.getOrNull(index + shift) ?: continue
            val pageThumbnail = thumbnails.getOrPut(page) { decode(page).thumbnail() }
            val alignment = thumbnail.align(pageThumbnail)
            if (alignment.score >= MIN_SCORE) {
                lastShift = shift
                return EnglishPage(decode(page), alignment)
            }
        }
        null
    }

    fun recycle() = loader.recycle()

    private fun shiftsToTry() = (0..MAX_SHIFT).flatMap { listOf(lastShift + it, lastShift - it) }.distinct()

    private fun decode(page: ReaderPage): PageBitmap =
        ImageDecoder.open(page.stream!!()).use(PageBitmap::decode)
}

class EnglishPage(val image: PageBitmap, val alignment: PageAlignment)

private const val MAX_SHIFT = 6

// The same page in two scans scores above 0.65, and different pages stay below 0.5
private const val MIN_SCORE = 0.58f
