package eu.kanade.tachiyomi.ui.reader.viewer.pager

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import com.davemorrissey.labs.subscaleview.CropBorders
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageErrorView
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderPageImageView
import eu.kanade.tachiyomi.ui.reader.viewer.ReaderProgressIndicator
import eu.kanade.tachiyomi.ui.reader.viewer.processPagedImage
import eu.kanade.tachiyomi.util.system.readerBackgroundColor
import eu.kanade.tachiyomi.util.view.isVisibleOnScreen
import eu.kanade.tachiyomi.widget.ViewPagerAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import logcat.LogPriority
import okio.Buffer
import okio.BufferedSource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.core.common.util.system.panel.ContourPanelDetector
import tachiyomi.core.common.util.system.panel.PanelOrder
import tachiyomi.core.common.util.system.panel.PanelRect

/**
 * View of the ViewPager that contains a page of a chapter.
 */
@SuppressLint("ViewConstructor")
class PagerPageHolder(
    readerThemedContext: Context,
    val viewer: PagerViewer,
    val page: ReaderPage,
) : ReaderPageImageView(readerThemedContext), ViewPagerAdapter.PositionableView {

    /**
     * Item that identifies this view. Needed by the adapter to not recreate views.
     */
    override val item
        get() = page

    /**
     * Loading progress bar to indicate the current progress.
     */
    private var progressIndicator: ReaderProgressIndicator? = null // = ReaderProgressIndicator(readerThemedContext)

    /**
     * Error layout to show when the image fails to load.
     */
    private var errorLayout: ReaderPageErrorView? = null

    private val scope = MainScope()

    /**
     * Job for loading the page and processing changes to the page's status.
     */
    private var loadJob: Job? = null

    /**
     * Detected panels of the displayed image in reading order, normalised to 0..1 of the image as
     * shown (after split and crop). Empty when panel navigation is off, detection hasn't finished,
     * failed, or found fewer than 2 panels.
     */
    private var panels: List<PanelRect> = emptyList()

    /** Whether panel navigation has at least two panels to step through on this page. */
    val hasPanels: Boolean
        get() = panels.size >= 2

    /**
     * Index into [panels] of the panel currently zoomed to, or -1 for the full page.
     */
    private var panelIndex = -1

    /**
     * Job running panel detection for the current image, off the main thread.
     */
    private var detectJob: Job? = null

    /**
     * Whether the displayed image was rotated to fit. Rotated pages skip panel detection.
     */
    private var rotated = false

    /**
     * True once detection has completed for the current image (with or without panels found).
     */
    private var detectionFinished = false

    init {
        pageColorFilter = viewer.pageColorFilter
        loadJob = scope.launch { loadPageAndProcessStatus() }
    }

    /**
     * Called when this view is detached from the window. Unsubscribes any active subscription.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        loadJob?.cancel()
        loadJob = null
        detectJob?.cancel()
        detectJob = null
    }

    private fun initProgressIndicator() {
        if (progressIndicator == null) {
            progressIndicator = ReaderProgressIndicator(context)
            addView(progressIndicator)
        }
    }

    /**
     * Loads the page and processes changes to the page's status.
     *
     * Returns immediately if the page has no PageLoader.
     * Otherwise, this function does not return. It will continue to process status changes until
     * the Job is cancelled.
     */
    private suspend fun loadPageAndProcessStatus() {
        val loader = page.chapter.pageLoader ?: return

        supervisorScope {
            launch(Dispatchers.IO) {
                loader.loadPage(page)
            }
            page.statusFlow.collectLatest { state ->
                when (state) {
                    Page.State.Queue -> setQueued()
                    Page.State.LoadPage -> setLoading()
                    Page.State.DownloadImage -> {
                        setDownloading()
                        page.progressFlow.collectLatest { value ->
                            progressIndicator?.setProgress(value)
                        }
                    }
                    Page.State.Ready -> setImage()
                    is Page.State.Error -> setError(state.error)
                }
            }
        }
    }

    /**
     * Called when the page is queued.
     */
    private fun setQueued() {
        initProgressIndicator()
        progressIndicator?.show()
        removeErrorLayout()
    }

    /**
     * Called when the page is loading.
     */
    private fun setLoading() {
        initProgressIndicator()
        progressIndicator?.show()
        removeErrorLayout()
    }

    /**
     * Called when the page is downloading.
     */
    private fun setDownloading() {
        initProgressIndicator()
        progressIndicator?.show()
        removeErrorLayout()
    }

    /**
     * Called when the page is ready.
     */
    private suspend fun setImage() {
        progressIndicator?.setProgress(0)
        detectJob?.cancel()
        detectJob = null
        panels = emptyList()
        panelIndex = -1
        detectionFinished = false
        updatePanelMask()

        val streamFn = page.stream ?: return

        try {
            val buffer = withContext(Dispatchers.IO) { streamFn().use { Buffer().readFrom(it) } }
            // Splitting, merging and sampling the background decode the image, which is CPU work
            val (source, isAnimated, background, analysisSource) = withContext(Dispatchers.Default) {
                val simplePaged = viewer.simplePaged
                // Rotated pages skip panel detection
                rotated = simplePaged.dualPageRotateToFit && ImageUtil.isWideImage(buffer)
                val source = simplePaged.processPagedImage(item, buffer, viewer is L2RPagerViewer) {
                    viewer.onPageSplit(item, it)
                }
                val isAnimated = ImageUtil.isAnimatedAndSupported(source)
                val background = if (!isAnimated && viewer.general.automaticBackground) {
                    ImageUtil.chooseBackground(context, source.peek().inputStream())
                } else {
                    null
                }
                // Independent in-memory copy for panel detection; decoding happens later off the IO path.
                val analysisSource = if (viewer.paged.page.panelNavigation && !isAnimated && !rotated) {
                    Buffer().also { source.peek().readAll(it) }
                } else {
                    null
                }
                LoadedImage(source, isAnimated, background, analysisSource)
            }
            withContext(Dispatchers.Main) {
                setImage(
                    source,
                    isAnimated,
                    Config(
                        zoomDuration = viewer.general.doubleTapAnimDuration,
                        minimumScaleType = viewer.paged.page.imageScaleType.value,
                        cropBorders = viewer.paged.page.cropBorders,
                        zoomStartPosition = viewer.imageZoomType,
                        landscapeZoom = viewer.paged.page.landscapeZoom && !viewer.paged.page.panelNavigation,
                    ),
                )
                if (!isAnimated) {
                    pageBackground = background
                }
                removeErrorLayout()
            }
            if (analysisSource != null) {
                detectJob = scope.launch(Dispatchers.Default) { detectPanels(analysisSource) }
            }
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, e)
            withContext(Dispatchers.Main) {
                setError(e)
            }
        }
    }

    /**
     * Runs panel detection on [analysisSource] (the processed image) and publishes the result to
     * [panels]. Falls back to landscape zoom when fewer than 2 panels are found.
     */
    private suspend fun detectPanels(analysisSource: BufferedSource) {
        try {
            val gray = ImageUtil.decodeGrayForAnalysis(
                analysisSource,
                findCrop = if (viewer.paged.page.cropBorders) {
                    { px, w, h -> CropBorders.findCropBorders(px, w, h) }
                } else {
                    null
                },
            )
            val start = System.currentTimeMillis()
            val ordered = if (gray != null) {
                val found = ContourPanelDetector().detect(gray)
                PanelOrder.sort(found, rightToLeft = viewer is R2LPagerViewer, isSpread = gray.width > gray.height)
            } else {
                emptyList()
            }
            logcat {
                "Panel detection: page ${page.number}, image ${gray?.width}x${gray?.height}, " +
                    "${ordered.size} panels in ${System.currentTimeMillis() - start}ms"
            }
            withContext(Dispatchers.Main) {
                panels = if (ordered.size >= 2) ordered else emptyList()
                detectionFinished = true
                if (panels.isEmpty() && viewer.paged.page.landscapeZoom && isVisibleOnScreen()) {
                    applyLandscapeZoom()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // panels stays empty (reset in setImage), so navigation falls back to page turns.
            logcat(LogPriority.ERROR, e) { "Panel detection failed" }
        }
    }

    override fun onPageSelected(forward: Boolean) {
        super.onPageSelected(forward)
        if (viewer.paged.page.panelNavigation && viewer.paged.page.landscapeZoom && detectionFinished &&
            panels.isEmpty()
        ) {
            applyLandscapeZoom(forward)
        }
    }

    /**
     * Panel cursor API: [panelIndex] -1 means the full page. Each function returns true only if it
     * consumed the navigation and the zoom was applied; the index never moves unless the zoom
     * succeeded, so callers fall through to a normal page turn on false.
     */
    fun stepPanelForward(): Boolean {
        if (panels.size < 2 || panelIndex == panels.lastIndex) return false
        if (!zoomToRegion(panels[panelIndex + 1])) return false
        panelIndex++
        updatePanelMask()
        return true
    }

    fun stepPanelBackward(): Boolean {
        if (panelIndex > 0) {
            if (!zoomToRegion(panels[panelIndex - 1])) return false
            panelIndex--
            updatePanelMask()
            return true
        }
        if (panelIndex == 0) {
            if (!zoomToFullPage()) return false
            panelIndex = -1
            updatePanelMask()
            return true
        }
        return false
    }

    fun enterAtLastPanel(): Boolean {
        if (panels.size < 2 || !zoomToRegion(panels.last(), animate = false)) return false
        panelIndex = panels.lastIndex
        updatePanelMask()
        return true
    }

    fun resetPanelCursor() {
        if (panelIndex != -1) {
            panelIndex = -1
            val _ = zoomToFullPage(animate = false)
            updatePanelMask()
        }
    }

    /** Masks everything outside the current panel when panel isolation is on; clears it otherwise. */
    private fun updatePanelMask() {
        val region = if (viewer.paged.page.panelIsolation && panelIndex >= 0) panels.getOrNull(panelIndex) else null
        setPanelMask(region, context.readerBackgroundColor(viewer.general.theme))
    }

    private data class LoadedImage(
        val source: BufferedSource,
        val isAnimated: Boolean,
        val background: Drawable?,
        val analysisSource: Buffer?,
    )

    /**
     * Called when the page has an error.
     */
    private fun setError(error: Throwable?) {
        progressIndicator?.hide()
        showErrorLayout(error)
    }

    override fun onImageLoaded() {
        super.onImageLoaded()
        progressIndicator?.hide()
    }

    /**
     * Called when an image fails to decode.
     */
    override fun onImageLoadError(error: Throwable?) {
        super.onImageLoadError(error)
        setError(error)
    }

    /**
     * Called when an image is zoomed in/out.
     */
    override fun onScaleChanged(newScale: Float) {
        super.onScaleChanged(newScale)
        viewer.activity.hideMenu()
    }

    private fun showErrorLayout(error: Throwable?) {
        val errorLayout = errorLayout ?: ReaderPageErrorView(context).also {
            addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            errorLayout = it
        }
        errorLayout.bind(
            page = page,
            error = error,
            sourceId = viewer.activity.viewModel.manga?.source,
            onButtonPressChange = { pressed -> viewer.pager.setGestureDetectorEnabled(!pressed) },
        )
    }

    /**
     * Removes the decode error layout from the holder, if found.
     */
    private fun removeErrorLayout() {
        errorLayout?.let(::removeView)
        errorLayout = null
    }
}
