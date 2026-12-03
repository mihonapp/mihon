package eu.kanade.tachiyomi.ui.reader.viewer.webgpu

import android.graphics.RectF
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import ca.mpreg.webgpuviewer.viewer.ImagePage
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuous
import ca.mpreg.webgpuviewer.viewer.ImageViewerContinuousState
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.translation.TranslationGeometry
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

    /**
     * Where the GPU canvas sits in the window. Page rects are computed in canvas space and only
     * become window rects once this is added, which is what the overlay works in.
     */
    private var windowOrigin = Offset.Zero

    private val geometryProvider: (Int) -> TranslationGeometry.Frame? = { frameFor(it) }

    /** Frame stamp and result of the last geometry build, so one frame costs one walk. */
    private var geometryStamp = 0L
    private var geometryCache: Map<Int, TranslationGeometry.Frame> = emptyMap()

    @Composable
    override fun Content(modifier: Modifier) {
        ImageViewerContinuous(
            modifier = modifier
                .onGloballyPositioned { windowOrigin = it.positionInWindow() }
                .mouseWheelInput(this),
            state = state,
        )
    }

    override val visibleHeight: Int get() = state.height

    /**
     * Where a page sits on screen, in window coordinates, for the translation overlay.
     *
     * The GPU reader paints every page into one canvas, so there is no page view to ask and the
     * overlay had to guess a whole-page fit — which is wrong the moment the strip scrolls and
     * refused outright for a tall page. The state keeps the strip as a stack of slots: the page
     * the reader is on is slot 0, its top sits `scrollY` above the viewport top, and each further
     * page starts a slot lower. Pages above it are reached through the negative indices the
     * state's own page fetch accepts.
     *
     * One build per frame serves every box the overlay draws, since each lookup walks the strip.
     */
    private fun frameFor(readerIndex: Int): TranslationGeometry.Frame? {
        val stamp = SystemClock.uptimeMillis()
        if (stamp != geometryStamp) {
            geometryStamp = stamp
            geometryCache = buildGeometry()
        }
        return geometryCache[readerIndex]
    }

    private fun buildGeometry(): Map<Int, TranslationGeometry.Frame> {
        val st = state
        if (st.width <= 0 || st.height <= 0) return emptyMap()
        val scale = st.scale.takeIf { it > 0f } ?: return emptyMap()
        val viewWidth = st.width.toFloat()
        val width = viewWidth * scale
        // The strip is viewport-wide at scale 1; panning shifts every page sideways with it, and
        // the pan is kept as a fraction of that width so it survives a resize.
        val left = windowOrigin.x - st.offsetX * viewWidth * scale
        val anchorTop = windowOrigin.y - st.scrollY * scale
        val frames = HashMap<Int, TranslationGeometry.Frame>()
        // Only the pages the panel can show: the strip may be walked further, but the overlay
        // has no business drawing a page the reader is not looking at.
        val window = TranslationGeometry.window

        var below = 0
        var top = anchorTop
        while (below < GEOMETRY_PAGE_WALK) {
            val page = st.getPage(below) ?: break
            val index = readerPageIndexOf(page)
            if (index != null && (window == null || index in window)) {
                frameOf(st, page, left, top, width, scale)?.let { frames[index] = it }
            }
            top += st.getPageSlotHeight(page) * scale
            below++
            // Nothing past the window's last page can be drawn, so stop accumulating.
            if (index != null && window != null && index >= window.last) break
        }

        var above = -1
        top = anchorTop
        while (above > -GEOMETRY_PAGE_WALK) {
            val page = st.getPage(above) ?: break
            top -= st.getPageSlotHeight(page) * scale
            val index = readerPageIndexOf(page)
            if (index != null && (window == null || index in window)) {
                frameOf(st, page, left, top, width, scale)?.let { frames[index] = it }
            }
            above--
            if (index != null && window != null && index <= window.first) break
        }
        return frames
    }

    private fun readerPageIndexOf(page: ImagePage): Int? =
        (viewerPageFor(page) as? ViewerReaderPage)?.page?.index

    private fun frameOf(
        st: ImageViewerContinuousState,
        page: ImagePage,
        left: Float,
        top: Float,
        width: Float,
        scale: Float,
    ): TranslationGeometry.Frame? {
        val height = st.getPageHeight(page) * scale
        if (width <= 0f || height <= 0f) return null
        return TranslationGeometry.Frame(
            RectF(left, top, left + width, top + height),
            page.trimWidth,
            page.trimHeight,
            st.cropBorders,
        )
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

    init {
        state.backgroundColor = readerBackgroundColor()
        // No page views to ask: the translation overlay reads the rects from here instead.
        TranslationGeometry.liveProvider = geometryProvider

        state.onViewport = { readThrough ->
            val pageChanged = readThrough !== lastReadThrough
            if (pageChanged) {
                lastReadThrough = readThrough
                readThrough?.let { select(it) }
            }

            val page0 = state.getPage(0)
            val edge = (page0 is TransitionPage && page0.prevChapter == null) ||
                (readThrough is TransitionPage && readThrough.nextChapter == null)

            // A transition fills the screen but never becomes currentPage here — the scroll walk
            // stops before it — so the translation overlay's boxes would otherwise stay drawn
            // over it, still pointing at the chapter's last page.
            val transition = readThrough is TransitionPage
            if (transition != reportedTransition) {
                reportedTransition = transition
                scope.launch { activity.onChapterTransitionActive(transition) }
            }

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

    /** Last transition state handed to the activity, so it is reported only when it flips. */
    @Volatile
    private var reportedTransition = false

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
        // Only ours: the next viewer has its own, possibly registered before this one goes away.
        if (TranslationGeometry.liveProvider === geometryProvider) {
            TranslationGeometry.liveProvider = null
        }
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

/** Pages walked in each direction to find the one the overlay asks about. */
private const val GEOMETRY_PAGE_WALK = 16
