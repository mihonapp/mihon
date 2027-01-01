package eu.kanade.tachiyomi.ui.reader.viewer.webgpu

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import ca.mpreg.webgpuviewer.viewer.ImagePage
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuous
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuousState
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.viewer.mouseWheelInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max

class WebGpuViewerContinuous(activity: ReaderActivity, val useGap: Boolean = false) :
    WebGpuViewer(activity, isReversed = false, isVertical = true, viewerState = ImageViewerContinuousState()) {

    override val isContinuous: Boolean get() = true

    // How many pages the viewport shows depends on the zoom, and a page on screen has to be
    // decoded rather than merely reserved - so the window follows what the last frame reached.
    override val preloadAhead get() = max(3, state.pagesBelow)
    override val preloadBehind get() = max(2, state.pagesAbove)

    override val cacheSize get() = 2 + 2 * max(4, state.pagesAbove + state.pagesBelow)

    private val state get() = viewerState as ImageViewerContinuousState

    @Composable
    override fun Content(modifier: Modifier) {
        ImageViewerContinuous(modifier = modifier.mouseWheelInput(this), state = state)
    }

    // A step of the library's own pinch, which is private: it offsets x like the paged viewer does, but scrolls y
    // from the top of the screen
    override fun zoomBy(factor: Float, focus: Offset) {
        if (state.width <= 0 || state.height <= 0) return
        val scale = (state.scale * factor).coerceIn(state.minScale, state.maxScale)
        val diff = 1 / scale - 1 / state.scale
        val maxOffsetX = max(0f, (scale - 1) / (2 * scale))
        val offsetX = state.offsetX + (focus.x / state.width - 0.5f) * diff
        state.offsetX = offsetX.coerceIn(-maxOffsetX, maxOffsetX)
        state.scale = scale
        state.scrollBy(-focus.y * diff)
        state.invalidate()
    }

    override val isScrollable = true

    private var scrollEnd: Job? = null

    override fun scrollBy(distance: Float) {
        // The state reports progress and the ends of the chapters only while panning or flinging, so this passes for a
        // drag until it stops
        state.isPanning = true
        state.scrollBy(distance)
        state.invalidate()
        scrollEnd?.cancel()
        scrollEnd = scope.launch {
            delay(SCROLL_END_DELAY_MS)
            state.isPanning = false
            state.invalidate()
        }
    }

    // What the last frame reached, as preloadAhead and preloadBehind have it
    private var reachedAhead = preloadAhead
    private var reachedBehind = preloadBehind

    /**
     * Asks for the pages a frame reaches past those of the one before. Pages can come in shorter than they were while
     * loading, and zooming out shows more, both without a turn of the page.
     */
    private fun preloadReached() {
        val ahead = preloadAhead
        val behind = preloadBehind
        val isFurther = ahead > reachedAhead || behind > reachedBehind
        reachedAhead = ahead
        reachedBehind = behind
        if (isFurther) scope.launch { currentPage?.let { preloadPages(it) } }
    }

    init {
        // Each frame ends with fetching the pages next to those it reached
        val fetchPage = state.fetchPage
        state.fetchPage = { index ->
            preloadReached()
            fetchPage?.invoke(index)
        }

        state.backgroundColor = readerBackgroundColor()

        state.onViewport = { readThrough ->
            val pageChanged = readThrough !== lastReadThrough
            if (pageChanged) {
                lastReadThrough = readThrough
                readThrough?.let { select(it) }
            }

            val page0 = state.getPage(0)
            val edge = (page0 is TransitionPage && page0.prevChapter == null) ||
                (readThrough is TransitionPage && readThrough.nextChapter == null)

            val first = wasAtEdge == null
            val edgeChanged = edge != wasAtEdge
            wasAtEdge = edge
            if (edge) {
                if (edgeChanged) scope.launch { activity.showMenu() }
            } else if (!first && (edgeChanged || pageChanged) && !activity.isScrollingThroughPages) {
                scope.launch { activity.hideMenu() }
            }
        }
    }

    /** Null until the first frame, so opening mid-document neither shows nor hides. */
    @Volatile
    private var wasAtEdge: Boolean? = null

    @Volatile
    private var lastReadThrough: ImagePage? = null

    /**
     * Mark [imagePage] read - its bottom has cleared the viewport, which is later than
     * onPageChange's "top arrived" and the reason this mode selects from here: scrolling up to
     * reveal the page above would otherwise walk progress back past pages still on screen.
     */
    private fun select(imagePage: ImagePage) {
        val page = readerPageFor(imagePage) ?: return
        scope.launch { activity.onPageSelected(page) }
    }

    private fun readerPageFor(imagePage: ImagePage): ReaderPage? {
        // Off the page itself: a transition page is never currentPage (the scroll walk stops
        // before it), so it is the first thing a preload evicts.
        if (imagePage is TransitionPage) return imagePage.prevChapter?.pages?.lastOrNull()

        // Only an image page needs the lookup - nothing on it names its ReaderPage. Evicted
        // means scrolled well clear of, so there is no progress left to report.
        return (viewerPageFor(imagePage) as? ViewerReaderPage)?.page
    }

    override fun destroy() {
        state.onViewport = null
        lastReadThrough = null
        wasAtEdge = null
        super.destroy()
    }

    private fun scrollByHalfPage(direction: Int) {
        state.animateScroll(direction * state.height / 2f)
    }

    override fun moveRight() = scrollByHalfPage(1)

    override fun moveLeft() = scrollByHalfPage(-1)

    override fun moveToPage(page: ReaderPage) {
        super.moveToPage(page)
        wasAtEdge = null
        lastReadThrough = null
        // Also for a jump to the page already showing, which turns nothing to slide in.
        state.resetScroll()
    }

    override fun animateTurn(direction: Int, fromSpread: ImagePage) {
        state.animateSlideIn(direction)
    }
}

/** Long enough to bridge the frames between steps of a scroll. */
private const val SCROLL_END_DELAY_MS = 100L
