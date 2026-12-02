package eu.kanade.tachiyomi.ui.reader.viewer

import android.view.ViewConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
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

    /**
     * Height this viewer can actually show, or 0 while it has not been laid out yet.
     *
     * Not the window height: the translation panel takes the bottom of the window, and a scroll
     * step computed from the window then skipped the art behind the panel, which was never shown.
     */
    val visibleHeight: Int get() = 0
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
    override fun create() = MouseWheelInputNode(ViewerEasing(viewer))

    override fun update(node: MouseWheelInputNode) {
        if (node.easing.viewer != viewer) node.easing = ViewerEasing(viewer)
    }
}

private class MouseWheelInputNode(var easing: ViewerEasing) : Modifier.Node(), PointerInputModifierNode {

    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        // The initial pass comes before the content's own handling, so the wheel never scrolls it as well
        if (pass != PointerEventPass.Initial || pointerEvent.type != PointerEventType.Scroll) return
        val change = pointerEvent.changes.first()
        val delta = change.scrollDelta.y
        if (delta == 0f) return

        val viewer = easing.viewer
        when {
            // Zooms in by 1.25x for each notch the wheel turns up, and out by as much for each notch down
            pointerEvent.keyboardModifiers.isCtrlPressed -> {
                easing.zoomBy(1.25f.pow(-delta), change.position, coroutineScope)
            }
            // As far for a notch as the system scrolls views
            viewer.isScrollable -> {
                val scrollFactor = ViewConfiguration.get(requireView().context).scaledVerticalScrollFactor
                easing.scrollBy(delta * scrollFactor, coroutineScope)
            }
            delta > 0 -> viewer.moveForward()
            else -> viewer.moveBackward()
        }
        // Every wheel event, as once one is consumed Compose stops passing that pointer's events to an embedded view
        pointerEvent.changes.forEach { it.consume() }
    }

    override fun onCancelPointerInput() {}
}
