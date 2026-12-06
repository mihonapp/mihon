package eu.kanade.tachiyomi.ui.reader.viewer.webtoon

import android.graphics.ColorFilter
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.WebtoonLayoutManager
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.tachiyomi.ui.reader.ContinuousJoinScroll
import eu.kanade.tachiyomi.ui.reader.model.ChapterTransition
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import eu.kanade.tachiyomi.ui.reader.setting.GeneralSettings
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.viewer.LocalPageColorFilter
import eu.kanade.tachiyomi.ui.reader.viewer.LongStripSettings
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImageView
import eu.kanade.tachiyomi.ui.reader.viewer.Viewer
import eu.kanade.tachiyomi.ui.reader.viewer.ViewerChapterJoin
import eu.kanade.tachiyomi.ui.reader.viewer.collectChanges
import eu.kanade.tachiyomi.ui.reader.viewer.mouseWheelInput
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import mihon.app.di.appGraph
import tachiyomi.core.common.util.system.logcat
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Implementation of a [Viewer] to display pages with a [RecyclerView].
 */
class WebtoonViewer(val activity: ReaderActivity, val isContinuous: Boolean = true) : Viewer {

    val graph by lazy { activity.appGraph }
    val downloadManager by lazy { graph.downloadManager }
    val readerPreferences by lazy { graph.readerPreferences }

    private val scope = MainScope()

    /**
     * Recycler view used by this viewer.
     */
    val recycler = WebtoonRecyclerView(activity)

    /**
     * Frame containing the recycler view.
     */
    private val frame = WebtoonFrame(activity)

    /**
     * Distance to scroll when the user taps on one side of the recycler view.
     */
    private val scrollDistance = activity.resources.displayMetrics.heightPixels * 3 / 4

    /**
     * Layout manager of the recycler view.
     */
    private val layoutManager = WebtoonLayoutManager(activity, scrollDistance)

    private val settingsViewModel = activity.settingsViewModel

    /**
     * Settings every long strip viewer uses, like crop image borders.
     */
    val longStrip: LongStripSettings
        get() = settingsViewModel.longStrip.value

    /**
     * Settings only the webtoon viewers use, like side padding or tap zones.
     */
    val simpleLongStrip: SimpleLongStripSettings
        get() = settingsViewModel.simpleLongStrip.value

    /**
     * Settings shared by every viewer, like allow taps or page transitions.
     */
    val general: GeneralSettings
        get() = settingsViewModel.general.value

    private val webtoonItems = WebtoonItems()

    /**
     * Adapter of the recycler view.
     */
    private val adapter = WebtoonAdapter(this, webtoonItems)

    private val tracker = WebtoonPageTracker(
        activity,
        webtoonItems,
        readerPreferences.readerHideThreshold.get().threshold,
    )

    init {
        recycler.sidePaddingPercent = simpleLongStrip.page.sidePadding
        recycler.setItemViewCacheSize(RECYCLER_VIEW_CACHE_SIZE)
        recycler.isVisible = false // Don't let the recycler layout yet
        recycler.layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        recycler.isFocusable = false
        recycler.itemAnimator = null
        recycler.layoutManager = layoutManager
        recycler.adapter = adapter
        recycler.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    val joined = activity.viewModel.state.value.viewerChapters?.joinedChapters.orEmpty()
                    val continuousStrip = activity.viewModel.isChapterJoinContinuous() && joined.size > 1
                    val firstVisible = if (continuousStrip) {
                        topReaderPageAdapterPosition()
                    } else {
                        layoutManager.findFirstVisibleItemPosition()
                    }
                    val lastEndVisible = layoutManager.findLastEndVisibleItemPosition()
                    val reportPosition = if (continuousStrip) {
                        firstVisible
                    } else {
                        lastEndVisible
                    }
                    onScrolled(pos = reportPosition)
                    if (!activity.viewModel.isContinuousJoinScrollSuppressed()) {
                        rememberStripPlace()
                    }
                    tracker.onScrolledBy(
                        dy = dy.toFloat(),
                        firstVisible = firstVisible,
                        lastEndVisible = lastEndVisible,
                    )
                    activity.viewModel.onContinuousJoinScroll(
                        firstVisible = firstVisible,
                        lastVisible = lastEndVisible,
                        items = adapter.items,
                    )
                }

                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        val joined = activity.viewModel.state.value.viewerChapters?.joinedChapters.orEmpty()
                        val firstVisible = if (
                            activity.viewModel.isChapterJoinContinuous() &&
                            joined.size > 1
                        ) {
                            topReaderPageAdapterPosition()
                        } else {
                            layoutManager.findFirstVisibleItemPosition()
                        }
                        val lastEndVisible = layoutManager.findLastEndVisibleItemPosition()
                        activity.viewModel.onContinuousJoinScrollIdle(
                            firstVisible = firstVisible,
                            lastVisible = lastEndVisible,
                            itemCount = adapter.itemCount,
                            items = adapter.items,
                        )
                    } else {
                        activity.viewModel.onContinuousJoinScrollActive()
                    }
                }
            },
        )
        recycler.tapListener = { event ->
            val viewPosition = IntArray(2)
            recycler.getLocationOnScreen(viewPosition)
            val viewPositionRelativeToWindow = IntArray(2)
            recycler.getLocationInWindow(viewPositionRelativeToWindow)
            val pos = Offset(
                (event.rawX - viewPosition[0] + viewPositionRelativeToWindow[0]) / recycler.width,
                (event.rawY - viewPosition[1] + viewPositionRelativeToWindow[1]) / recycler.originalHeight,
            )
            activity.onViewerTap(pos)
        }
        recycler.longTapListener = f@{ event ->
            if (activity.viewModel.state.value.menuVisible || general.longTapEnabled) {
                val child = recycler.findChildViewUnder(event.x, event.y)
                if (child != null) {
                    val position = recycler.getChildAdapterPosition(child)
                    val item = adapter.items.getOrNull(position)
                    if (item is ReaderPage) {
                        activity.onPageLongTap(item)
                        return@f true
                    }
                }
            }
            false
        }

        settingsViewModel.general.collectChanges(scope) { old, new ->
            if (old != null && old.theme != new.theme) {
                ActivityCompat.recreate(activity)
            }
            if (old != null &&
                (
                    old.chapterJoinMode != new.chapterJoinMode ||
                        old.continuousChapterGapDp != new.continuousChapterGapDp ||
                        old.continuousJoinBufferBack != new.continuousJoinBufferBack ||
                        old.continuousJoinBufferForward != new.continuousJoinBufferForward
                    )
            ) {
                activity.viewModel.reloadViewerChapters()
            }
        }
        settingsViewModel.longStrip.collectChanges(scope) { old, new ->
            if (old != null && old.cropBorders != new.cropBorders) {
                refreshAdapter()
            }
            if (old?.zoomOutDisabled != new.zoomOutDisabled) {
                frame.zoomOutDisabled = new.zoomOutDisabled
            }
        }
        settingsViewModel.simpleLongStrip.collectChanges(scope) { old, new ->
            if (old != null && old.page != new.page) {
                recycler.sidePaddingPercent = new.page.sidePadding
                refreshAdapter()
            }
            if (old?.doubleTapZoom != new.doubleTapZoom) {
                frame.doubleTapZoom = new.doubleTapZoom
            }
        }

        frame.layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        frame.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        frame.addView(recycler)
    }

    /** The page images' colours, for pages bound later - see [LocalPageColorFilter]. */
    var pageColorFilter: ColorFilter? = null
        private set

    /** Every page view made, as the recycler's cached ones are neither children nor always bound again. */
    private val pageViews = Collections.newSetFromMap(WeakHashMap<ReaderPageImageView, Boolean>())

    fun onPageViewCreated(view: ReaderPageImageView) {
        pageViews += view
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val filter = LocalPageColorFilter.current
        val pageFilter = remember(filter) { filter?.asAndroidColorFilter() }
        SideEffect {
            pageColorFilter = pageFilter
            pageViews.forEach { it.pageColorFilter = pageFilter }
        }
        AndroidView(
            factory = { frame },
            modifier = modifier.mouseWheelInput(this),
        )
    }

    // The pinch's own step, which zooms around the centre rather than the focus
    override fun zoomBy(factor: Float, focus: Offset) = recycler.onScale(factor)

    override val isScrollable = true

    /** The fraction of a pixel [scrollBy] couldn't scroll yet, as the recycler only scrolls whole ones. */
    private var scrollRemainder = 0f

    override fun scrollBy(distance: Float) {
        scrollRemainder += distance
        val pixels = scrollRemainder.toInt()
        scrollRemainder -= pixels
        recycler.scrollBy(0, pixels)
    }

    /**
     * Destroys this viewer. Called when leaving the reader or swapping viewers.
     */
    override fun destroy() {
        super.destroy()
        scope.cancel()
    }

    /**
     * Tells this viewer to set the given [chapters] as active.
     */
    override fun setChapters(chapters: ViewerChapters) {
        val forceTransition = when (general.chapterJoinMode) {
            ReaderPreferences.ChapterJoinMode.DEFAULT ->
                general.alwaysShowChapterTransition || tracker.currentPage is ChapterTransition
            ReaderPreferences.ChapterJoinMode.CONTINUOUS ->
                tracker.currentPage is ChapterTransition
        }
        val keepStripPlace = recycler.isVisible &&
            general.chapterJoinMode == ReaderPreferences.ChapterJoinMode.CONTINUOUS &&
            chapters.joinedChapters.size > 1
        // Don't sample here. A rebuild's layout reports the bottom child as the first
        // visible one, and scrolling that page to the top throws the reader forward.
        val relayoutEpoch = if (keepStripPlace) {
            activity.viewModel.suppressContinuousJoinScroll()
        } else {
            null
        }
        val anchor = if (keepStripPlace) stripPlaceAnchor() else scrollAnchor()
        if (keepStripPlace) {
            recycler.suppressLayout(true)
        }
        try {
            adapter.setChapters(chapters, forceTransition, chapterJoin())
            restoreStripPlace(anchor)
        } finally {
            if (keepStripPlace) {
                recycler.suppressLayout(false)
            }
        }
        if (relayoutEpoch != null) {
            val heldAnchor = anchor
            recycler.post {
                restoreStripPlace(heldAnchor)
                recycler.post { activity.viewModel.releaseContinuousJoinScroll(relayoutEpoch) }
            }
        }

        if (recycler.isGone) {
            logcat { "Recycler first layout" }
            val pages = chapters.currChapter.pages ?: return
            moveToPage(pages[min(chapters.currChapter.requestedPage, pages.lastIndex)])
            recycler.isVisible = true
        }
    }

    /**
     * Tells this viewer to move to the given [page].
     */
    override fun moveToPage(page: ReaderPage) {
        val position = adapter.items.indexOf(page)
        if (position != -1) {
            layoutManager.scrollToPositionWithOffset(position, 0)
            if (layoutManager.findLastEndVisibleItemPosition() == -1) {
                onScrolled(pos = position)
            }
        } else {
            logcat { "Page $page not found in adapter" }
        }
    }

    override fun moveToJoinedAdjacentChapter(forward: Boolean): Boolean {
        val viewModel = activity.viewModel
        val viewerChapters = viewModel.state.value.viewerChapters ?: return false
        val readingChapter = viewModel.state.value.currentChapter ?: return false

        val joined = viewerChapters.joinedChapters
        val targetChapter = if (joined.isNotEmpty()) {
            val index = joined.indexOfFirst { it.chapter.id == readingChapter.chapter.id }
            if (index == -1) return false
            joined.getOrNull(index + if (forward) 1 else -1)
        } else {
            if (forward) viewerChapters.nextChapter else viewerChapters.prevChapter
        } ?: return false

        val targetPage = if (forward) {
            targetChapter.pages?.firstOrNull()
        } else {
            targetChapter.pages?.lastOrNull()
        } ?: return false
        moveToPage(targetPage)
        return true
    }

    /** Page at the top of the continuous strip, and how far its view sits from the top. */
    private var stripPlacePage: ReaderPage? = null
    private var stripPlaceOffset: Int = 0

    /**
     * Page crossing the top of the screen, by view coordinates.
     * Child order after a scroll toward the start starts at the bottom of the viewport, so the
     * layout manager's first-visible position is a later chapter and must not be used as the anchor.
     */
    private fun topReaderPageOnScreen(): Pair<ReaderPage, Int>? {
        var pageAtTop: ReaderPage? = null
        var topOfPage = Int.MAX_VALUE
        var positionAtTop = RecyclerView.NO_POSITION
        for (index in 0 until recycler.childCount) {
            val child = recycler.getChildAt(index) ?: continue
            if (child.bottom <= 0 || child.top >= recycler.height) continue
            val position = recycler.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION) continue
            if (child.height <= 0) continue
            val page = adapter.items.getOrNull(position) as? ReaderPage ?: continue
            if (child.top < topOfPage) {
                topOfPage = child.top
                pageAtTop = page
                positionAtTop = position
            } else if (child.top == topOfPage) {
                // Two pages with the same top means the layout pass has not placed them yet.
                pageAtTop = null
                break
            }
        }
        val page = pageAtTop ?: return null
        if (positionAtTop == RecyclerView.NO_POSITION) return null
        return page to topOfPage
    }

    private fun topReaderPageAdapterPosition(): Int {
        val placed = topReaderPageOnScreen() ?: return layoutManager.findFirstVisibleItemPosition()
        return adapter.items.indexOfFirst { it === placed.first }
            .takeIf { it != -1 }
            ?: layoutManager.findFirstVisibleItemPosition()
    }

    private fun rememberStripPlace() {
        if (!activity.viewModel.isChapterJoinContinuous()) return
        val placed = topReaderPageOnScreen() ?: return
        stripPlacePage = placed.first
        stripPlaceOffset = placed.second
    }

    private fun restoreStripPlace(anchor: Pair<ReaderPage, Int>?) {
        val (page, offset) = anchor ?: return
        val position = adapter.items.indexOfFirst { it === page }
        if (position == -1) return
        layoutManager.scrollToPositionWithOffset(position, offset)
    }

    private fun stripPlaceAnchor(): Pair<ReaderPage, Int>? {
        val page = stripPlacePage ?: return null
        return page to stripPlaceOffset
    }

    private fun scrollAnchor(): Pair<ReaderPage, Int>? {
        if (recycler.isGone) {
            return null
        }
        val page = tracker.currentPage as? ReaderPage ?: return null
        val position = adapter.items.indexOfFirst { it === page }
        if (position == -1) {
            return null
        }
        val offset = layoutManager.findViewByPosition(position)?.top ?: return null
        return page to offset
    }

    private fun onScrolled(pos: Int? = null) {
        tracker.onScrolled(pos ?: layoutManager.findLastEndVisibleItemPosition())
    }

    /**
     * Scrolls up by [scrollDistance].
     */
    override fun moveBackward() {
        if (general.usePageTransitions) {
            recycler.smoothScrollBy(0, -scrollDistance)
        } else {
            recycler.scrollBy(0, -scrollDistance)
        }
    }

    /**
     * Scrolls down by [scrollDistance].
     */
    override fun moveForward() {
        if (general.usePageTransitions) {
            recycler.smoothScrollBy(0, scrollDistance)
        } else {
            recycler.scrollBy(0, scrollDistance)
        }
    }

    private fun chapterJoin(): ViewerChapterJoin {
        val gapPx = (general.continuousChapterGapDp * activity.resources.displayMetrics.density).toInt()
        val readerState = activity.viewModel.state.value
        return ViewerChapterJoin(
            mode = general.chapterJoinMode,
            gapPx = gapPx,
            insertGapItems = true,
            loadingEarlierChapter = readerState.continuousJoinLoadingEarlier,
            loadingLaterChapter = readerState.continuousJoinLoadingLater,
        )
    }

    /**
     * Notifies adapter of changes around the current page to trigger a relayout in the recycler.
     * Used when an image configuration is changed.
     */
    private fun refreshAdapter() {
        val position = layoutManager.findLastEndVisibleItemPosition()
        adapter.refresh()
        adapter.notifyItemRangeChanged(
            max(0, position - 3),
            min(position + 3, adapter.itemCount - 1),
        )
    }
}

// Double the cache size to reduce rebinds/recycles incurred by the extra layout space on scroll direction changes
private const val RECYCLER_VIEW_CACHE_SIZE = 4
