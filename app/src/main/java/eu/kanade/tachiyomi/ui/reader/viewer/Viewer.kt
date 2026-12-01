package eu.kanade.tachiyomi.ui.reader.viewer

import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.node.requireView
import androidx.compose.ui.unit.IntSize
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.tachiyomi.ui.reader.model.ViewerChapters
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow

/**
 * Interface for implementing a viewer.
 */
interface Viewer {

    /**
     * Draws this viewer.
     */
    @Composable
    fun Content(modifier: Modifier)

    /**
     * Destroys this viewer. Called when leaving the reader or swapping viewers.
     */
    fun destroy() {}

    /**
     * Tells this viewer to set the given [chapters] as active.
     */
    fun setChapters(chapters: ViewerChapters)

    /**
     * Tells this viewer to move to the given [page].
     */
    fun moveToPage(page: ReaderPage)

    /**
     * Moves forward through the pages.
     */
    fun moveForward()

    /**
     * Moves backward through the pages.
     */
    fun moveBackward()

    /**
     * Zooms by [factor] around [focus], in pixels of the viewer's content, at once like a step of a pinch.
     */
    fun zoomBy(factor: Float, focus: Offset) {}

    /**
     * Whether this viewer scrolls through its pages, with [scrollBy], rather than turning them.
     */
    val isScrollable: Boolean get() = false

    /**
     * Scrolls by [distance] pixels, at once, if [isScrollable].
     */
    fun scrollBy(distance: Float) {}
}

/**
 * The reader's grayscale and inverted colours, for page images only: transition, loading and error pages keep
 * theirs. Null when both are off.
 */
val LocalPageColorFilter = compositionLocalOf<ColorFilter?> { null }

/**
 * Zooms with Ctrl and the mouse wheel, and otherwise scrolls with it, or turns pages in a viewer that doesn't scroll.
 */
fun Modifier.mouseWheelInput(viewer: Viewer): Modifier = this then MouseWheelInputElement(viewer)

private data class MouseWheelInputElement(val viewer: Viewer) : ModifierNodeElement<MouseWheelInputNode>() {
    override fun create() = MouseWheelInputNode(viewer)

    override fun update(node: MouseWheelInputNode) {
        node.viewer = viewer
    }
}

private class MouseWheelInputNode(var viewer: Viewer) : Modifier.Node(), PointerInputModifierNode {

    /** Zoom the wheel asked for that isn't applied yet, as a factor. */
    private var pendingZoom = 1f
    private var zoomFocus = Offset.Zero

    /** Scrolling the wheel asked for that isn't applied yet, in pixels. */
    private var pendingScroll = 0f

    private var easeJob: Job? = null

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        // The initial pass comes before the content's own handling, so the wheel never scrolls it as well
        if (pass != PointerEventPass.Initial || pointerEvent.type != PointerEventType.Scroll) return
        val change = pointerEvent.changes.first()
        val delta = change.scrollDelta.y
        if (delta == 0f) return

        when {
            // Zooms in by 1.25x for each notch the wheel turns up, and out by as much for each notch down
            pointerEvent.keyboardModifiers.isCtrlPressed -> {
                pendingZoom *= 1.25f.pow(-delta)
                zoomFocus = change.position
                ease()
            }
            // As far for a notch as the system scrolls views
            viewer.isScrollable -> {
                pendingScroll += delta * ViewConfiguration.get(requireView().context).scaledVerticalScrollFactor
                ease()
            }
            delta > 0 -> viewer.moveForward()
            else -> viewer.moveBackward()
        }
        // Every wheel event, as once one is consumed Compose stops passing that pointer's events to an embedded view
        pointerEvent.changes.forEach { it.consume() }
    }

    override fun onCancelPointerInput() {}

    /**
     * Applies the pending zoom and scrolling over the next frames rather than at once, each frame taking about a third
     * of what is left, so a notch eases out like a pinch or a fling instead of jumping. Notches turned meanwhile add to
     * what is left, and zoom around where the cursor last was.
     */
    private fun ease() {
        if (easeJob?.isActive == true) return
        easeJob = coroutineScope.launch {
            try {
                while (abs(pendingZoom - 1f) > 0.001f || abs(pendingScroll) > 0.5f) {
                    withFrameNanos {}
                    // Zoom factors multiply, so a share of what is left is a power of it, not a fraction
                    val zoomStep = pendingZoom.pow(EASE_SHARE)
                    pendingZoom /= zoomStep
                    if (zoomStep != 1f) viewer.zoomBy(zoomStep, zoomFocus)

                    val scrollStep = pendingScroll * EASE_SHARE
                    pendingScroll -= scrollStep
                    if (scrollStep != 0f) viewer.scrollBy(scrollStep)
                }
                // What is left is too little to see, but applying it keeps notches up and down cancelling out
                if (pendingZoom != 1f) viewer.zoomBy(pendingZoom, zoomFocus)
                if (pendingScroll != 0f) viewer.scrollBy(pendingScroll)
            } finally {
                pendingZoom = 1f
                pendingScroll = 0f
            }
        }
    }
}

private const val EASE_SHARE = 0.35f
