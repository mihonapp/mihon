package eu.kanade.tachiyomi.ui.reader.translation

import android.graphics.RectF
import androidx.compose.runtime.mutableStateMapOf

/**
 * Where the page image currently sits on screen, published by the page views.
 *
 * Two access paths exist on purpose:
 * - [frame] reads snapshot state, so the overlay repaints whenever a view publishes a new rect;
 * - [read] asks the live view for its rect right now. Publishing relies on the view noticing its
 *   own layout and pan changes, which SubsamplingScaleImageView does a frame late; reading on
 *   demand keeps the boxes glued to the art even then.
 */
object TranslationGeometry {
    /**
     * [rect] is in window coordinates; [sourceWidth]/[sourceHeight] are the dimensions of the image
     * the view is actually showing, which differ from the raw file when borders are cropped or a
     * wide page is split.
     */
    data class Frame(
        val rect: RectF,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val cropBorders: Boolean = false,
    )

    private val frames = mutableStateMapOf<Int, Frame>()

    /** Live readers, one per visible page view. Main thread only. */
    private val providers = HashMap<Int, () -> Frame?>()

    /**
     * Live rect for a viewer that draws its pages itself, with no page views to ask.
     *
     * The GPU reader paints every page into one canvas, so [providers] never gets an entry and
     * the overlay fell back to guessing a whole-page fit — which is wrong the moment a strip
     * scrolls, and refused outright for a tall page. Such a viewer answers here instead.
     */
    var liveProvider: ((Int) -> Frame?)? = null

    /**
     * Pages the reader may show at once, declared by the controller from the reading mode: the
     * anchor alone when pages turn one at a time, the anchor and its neighbours in a strip.
     *
     * Enforced here rather than left to each viewer because it is the one place every lookup goes
     * through. A viewer that can locate pages far outside it — the GPU one walks the whole
     * canvas — would otherwise hand back rects for pages the panel does not list, and boxes
     * would be drawn for them.
     */
    var window: IntRange? = null

    /**
     * Notified on every published frame. The controller uses it to tell "the view is still
     * relaying out" (panel opening, page turn animation) from "geometry has settled", so the
     * scan starts only when the boxes would land where the art actually is.
     */
    var onFramePublished: (() -> Unit)? = null

    fun update(pageIndex: Int, frame: Frame) {
        frames[pageIndex] = frame.copy(rect = RectF(frame.rect))
        onFramePublished?.invoke()
    }

    fun frame(pageIndex: Int): Frame? = if (isVisible(pageIndex)) frames[pageIndex] else null

    /** Current rect straight from the view, falling back to the last published one. */
    fun read(pageIndex: Int): Frame? = if (isVisible(pageIndex)) readRaw(pageIndex) else null

    private fun readRaw(pageIndex: Int): Frame? =
        liveProvider?.invoke(pageIndex) ?: providers[pageIndex]?.invoke() ?: frames[pageIndex]

    /**
     * Current rect straight from the view, without touching snapshot state.
     *
     * Gesture handling must use this: a pointer coroutine that suspends on a pointer event and
     * resumes inside a snapshot keeps seeing the values from when it started, so a snapshot read
     * there can be an entire page turn out of date. Neither provider consults snapshot state, so
     * nothing here can be pinned.
     */
    fun peek(pageIndex: Int): Frame? = if (isVisible(pageIndex)) peekRaw(pageIndex) else null

    private fun peekRaw(pageIndex: Int): Frame? =
        liveProvider?.invoke(pageIndex) ?: providers[pageIndex]?.invoke()

    /** Without a declared window nothing is filtered: the viewer's own reach is the limit. */
    private fun isVisible(pageIndex: Int): Boolean = window?.contains(pageIndex) ?: true

    fun register(pageIndex: Int, provider: () -> Frame?) {
        providers[pageIndex] = provider
    }

    fun unregister(pageIndex: Int, provider: () -> Frame?) {
        if (providers[pageIndex] === provider) {
            providers.remove(pageIndex)
            // The holder went away (recycled or detached): its last published rect is stale by
            // definition. Leaving it in let a recycled pager page's frame win the containing
            // test — every pager page shares the same screen rect — which once republished an
            // early page's boxes over whatever page the reader was showing.
            frames.remove(pageIndex)
        }
    }

    /**
     * Page under a window-space point, preferring [fallback] when none contains it.
     *
     * Webtoon pages are drawn one after another with no gaps worth speaking of, so the page that
     * owns the top edge of the viewport is the one being read. The viewer's own current page lags
     * behind that edge, which is why text right at the top of the next page used to be skipped.
     *
     * Two details matter here:
     * - A view that is still registered (live) beats a leftover frame when several rects contain
     *   the point, as they transiently do during a pager page transition.
     * - The NEAREST frame is a real fallback, not a guess to remove: the webtoon viewport's top
     *   edge regularly falls where no frame contains it (holder recycling gap, chapter
     *   transition), and the nearest page there is the one being read. Removing it once broke
     *   top/bottom drawing and anchor sync on long strips.
     */
    fun pageAtWindow(x: Float, y: Float, fallback: Int): Int = resolveAtWindow(x, y, fallback, includeStale = true)

    /**
     * [pageAtWindow] restricted to views that are still attached.
     *
     * The pointer handler needs this. In the page-flip reader every page fills the same screen
     * rectangle, so one leftover frame from a recycled page is indistinguishable from the page
     * on screen — and worse, it makes the hit test answer "some earlier page". Only live views
     * are trusted here, and the reader's own anchor wins whenever its view really is under the
     * finger, because identical rectangles would otherwise leave the tie to map iteration order.
     */
    fun livePageAtWindow(x: Float, y: Float, fallback: Int): Int {
        val fallbackRect = peek(fallback)?.rect
        if (fallbackRect != null && fallbackRect.contains(x, y)) return fallback
        if (providers.isEmpty() && liveProvider != null) return probeAround(x, y, fallback)
        return resolveAtWindow(x, y, fallback, includeStale = false)
    }

    /**
     * [livePageAtWindow] for a viewer with no page views: it holds only the pages around
     * [fallback] — the one the reader is on — so those are the ones worth asking.
     */
    private fun probeAround(x: Float, y: Float, fallback: Int): Int {
        if (liveProvider == null) return fallback
        var containing: Int? = null
        var containingArea = 0f
        var nearest: Int? = null
        var nearestDistance = Float.MAX_VALUE
        for (index in (fallback - PAGE_PROBE)..(fallback + PAGE_PROBE)) {
            if (index < 0) continue
            // Through [peek], not the raw provider: a tap may not land on a page outside the
            // window even when the viewer could locate it.
            val rect = peek(index)?.rect ?: continue
            if (rect.width() <= 0f || rect.height() <= 0f) continue
            if (rect.contains(x, y)) {
                val area = rect.width() * rect.height()
                if (area > containingArea) {
                    containingArea = area
                    containing = index
                }
            } else {
                val distance = distanceSquared(rect, x, y)
                if (distance < nearestDistance) {
                    nearestDistance = distance
                    nearest = index
                }
            }
        }
        return containing ?: nearest ?: fallback
    }

    private fun resolveAtWindow(x: Float, y: Float, fallback: Int, includeStale: Boolean): Int {
        var liveBest: Int? = null
        var liveBestArea = 0f
        var staleBest: Int? = null
        var staleBestArea = 0f
        var nearest: Int? = null
        var nearestDistance = Float.MAX_VALUE

        val indices: Collection<Int> = if (includeStale) providers.keys + frames.keys else providers.keys.toList()
        for (index in indices) {
            val frame = if (includeStale) read(index) else peek(index)
            val rect = frame?.rect ?: continue
            if (rect.width() <= 0f || rect.height() <= 0f) continue
            if (rect.contains(x, y)) {
                val area = rect.width() * rect.height()
                if (providers.containsKey(index)) {
                    if (area > liveBestArea) {
                        liveBestArea = area
                        liveBest = index
                    }
                } else if (area > staleBestArea) {
                    staleBestArea = area
                    staleBest = index
                }
            } else {
                val distance = distanceSquared(rect, x, y)
                if (distance < nearestDistance) {
                    nearestDistance = distance
                    nearest = index
                }
            }
        }
        return liveBest ?: staleBest ?: nearest ?: fallback
    }

    /** Squared distance from a point to a rect, zero inside it. */
    private fun distanceSquared(rect: RectF, x: Float, y: Float): Float {
        val dx = when {
            x < rect.left -> rect.left - x
            x > rect.right -> x - rect.right
            else -> 0f
        }
        val dy = when {
            y < rect.top -> rect.top - y
            y > rect.bottom -> y - rect.bottom
            else -> 0f
        }
        return dx * dx + dy * dy
    }

    /**
     * Drops frames and views for pages far outside [indices]: pages whose holders were recycled
     * leave their last screen rect behind, and reading it back once drew a recycled page's boxes
     * over whatever page the reader was showing.
     */
    fun retain(indices: IntRange) {
        frames.keys.removeAll { it !in indices }
        providers.keys.removeAll { it !in indices }
    }

    fun clear() {
        frames.clear()
        window = null
    }
}

/** How far around the reader's page a viewer with no page views is probed for a tap. */
private const val PAGE_PROBE = 2
