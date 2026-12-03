package eu.kanade.tachiyomi.ui.reader.translation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tachiyomi.translation.model.NormalizedRect
import tachiyomi.translation.model.TranslationEntry
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Transparent layer over the page image.
 *
 * Gesture priority while translating: pinch zooms (never consumed here), a tap on a detected
 * region turns it into an entry, a tap on empty space does nothing, a drag past the touch slop
 * draws a new box, a long press inside an existing box moves it, and the small cross at a box's
 * top-right corner deletes it.
 *
 * Taps are deliberately not forwarded to the viewer any more: turning pages by tapping fought with
 * the scanner and made the overlay swallow or double-handle presses. While translating, page turns
 * belong to the volume keys / d-pad.
 */
@Composable
fun TranslationOverlay(
    controller: TranslationController,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    // Where this overlay sits in the window. Deliberately not snapshot state: the pointer
    // handler reads it the instant a finger lands, and a gesture resumed inside a snapshot
    // would keep seeing the position from before the reader's panel resized.
    val origin = remember { WindowOrigin() }
    var draft by remember { mutableStateOf<Rect?>(null) }
    var interacting by remember { mutableStateOf(false) }
    // Box positions come from live view reads, which are invisible to Compose: a plain webtoon
    // scroll publishes nothing, so without this per-frame tick the boxes froze mid-scroll and
    // drifted away from the art. Reading the tick inside the draw scopes redraws every frame
    // while the panel is open.
    val geometryTick = remember { mutableIntStateOf(0) }
    LaunchedEffect(state.panelVisible) {
        if (!state.panelVisible) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            geometryTick.intValue++
        }
    }
    val densityScale = LocalDensity.current.density
    val deleteRadius = DELETE_RADIUS_DP * densityScale
    val crossHalf = CROSS_HALF_DP * densityScale

    /**
     * Area covered by [index]'s image, in overlay-local coordinates, resolved on every call.
     *
     * Nothing may be captured here. The overlay lives across page turns, so a value taken once
     * — page index, geometry, even a fallback size — belongs to whichever page was current when
     * it was taken. That is exactly how every page but the first lost its boxes: the pointer
     * handler kept resolving against the page the panel had opened on.
     */
    fun areaOf(index: Int, content: Size, live: Boolean = false): Rect {
        // `live` asks the view directly first: a snapshot read inside a gesture coroutine can be
        // a whole page turn behind. The published frame stays a fallback because a page whose
        // view is detached has no provider left.
        val frame = (if (live) TranslationGeometry.peek(index) else null)
            ?: TranslationGeometry.read(index)
        if (frame != null) {
            return imageArea(content, frame.rect, origin.value, frame.sourceWidth to frame.sourceHeight)
        }
        // No geometry yet: only the reader's own page has a size worth trusting, and a long
        // strip's raw size produced a sliver — which is how manual boxes once became a thin line.
        if (index != controller.currentPageIndex()) return Rect.Zero
        // A viewer that reports its own geometry has no use for a guess: there a missing frame
        // means the page is not on screen, not that the layout is unknown.
        if (TranslationGeometry.liveProvider != null) return Rect.Zero
        val pageSize = controller.pageImageSize()
            ?.takeIf { it.first > 0 && it.second <= it.first * PAGE_LIKE_RATIO }
            ?: return Rect.Zero
        return fitRect(content, pageSize)
    }

    /**
     * Area for an entry's own page; entries are page-normalized, not viewport-normalized.
     * Gesture paths must use this one, so that nothing they read comes from snapshot state.
     */
    fun areaLive(index: Int, content: Size): Rect = areaOf(index, content, live = true)

    /** Page whose image sits under [point], preferring the reader's own page as [fallback]. */
    fun pageAt(point: Offset, fallback: Int): Int = TranslationGeometry.livePageAtWindow(
        origin.value.x + point.x,
        origin.value.y + point.y,
        fallback,
    )

    /** Normalized tap into [page]; false when no region on that page matched. */
    fun tapAt(point: Offset, page: Int, content: Size): Boolean {
        val area = areaLive(page, content)
        if (area.width <= 0f || area.height <= 0f) return false
        return controller.tapRegion(
            ((point.x - area.left) / area.width).coerceIn(0f, 1f),
            ((point.y - area.top) / area.height).coerceIn(0f, 1f),
            page,
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { origin.value = it.positionInWindow() }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        interacting = event.changes.size > 1
                    }
                }
            }
            // Keyed on the panel alone. The page index used to be part of the gesture's captured
            // state, and noticing a page turn required this coroutine to restart on a key that
            // never changed — so the handler kept serving the page the panel opened on. Every
            // page-dependent value is now resolved per gesture instead.
            .pointerInput(state.panelVisible) {
                if (!state.panelVisible) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (currentEvent.changes.size > 1) return@awaitEachGesture

                    val content = Size(size.width.toFloat(), size.height.toFloat())
                    // Resolved at touch time, from the views as they are now. Entries come from
                    // the controller directly rather than from the collected state, so a gesture
                    // resumed inside a snapshot cannot hit-test a list that has since changed.
                    val anchorPage = controller.currentPageIndex()
                    val entries = controller.state.value.entries

                    // Every hit test resolves the entry against ITS OWN page area: in the webtoon
                    // reader the boxes at the viewport's top and bottom belong to the neighbouring
                    // pages, and testing them against the current page's area made them dead.
                    val deleteId = hitDeleteCross(down.position, entries, content, ::areaLive, deleteRadius)
                    if (deleteId != null) {
                        down.consume()
                        waitForUpOrCancellation()
                        controller.delete(deleteId)
                        return@awaitEachGesture
                    }

                    val boxId = hitBox(down.position, entries, content, ::areaLive)
                    if (boxId != null) {
                        // Taking the press here keeps the reader's long-press menu out of the way.
                        down.consume()
                        val longPress = awaitLongPressOrCancellation(down.id)
                        if (longPress != null) {
                            val movedEntry = entries.firstOrNull { it.id == boxId }
                            val moveArea = movedEntry?.let { areaLive(it.pageIndex, content) }
                                ?.takeIf { it.width > 0f && it.height > 0f }
                            if (moveArea != null) {
                                var last = longPress.position
                                drag(longPress.id) { change ->
                                    val delta = change.position - last
                                    last = change.position
                                    controller.moveBox(boxId, delta.x / moveArea.width, delta.y / moveArea.height)
                                    change.consume()
                                }
                            }
                        }
                        return@awaitEachGesture
                    }

                    // Empty space: stay passive until the finger clearly drags, so a tap on a
                    // detected region can be handled and everything else is left alone.
                    val pressedAt = android.os.SystemClock.uptimeMillis()
                    val slop = awaitTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (slop == null) {
                        val held = android.os.SystemClock.uptimeMillis() - pressedAt
                        if (held < viewConfiguration.longPressTimeoutMillis) {
                            // Regions are normalized per page, so the tap is resolved against the
                            // page under the finger, not whatever page is "current".
                            val tapPage = pageAt(down.position, anchorPage)
                            // The published set follows the reader's own page; if the finger
                            // resolved to one it does not cover, ask the anchor before giving up.
                            if (!tapAt(down.position, tapPage, content) && tapPage != anchorPage) {
                                tapAt(down.position, anchorPage, content)
                            }
                        }
                        return@awaitEachGesture
                    }

                    var current = slop.position
                    draft = Rect(current, current)
                    var cancelled = false

                    drag(down.id) { change ->
                        if (currentEvent.changes.size > 1) {
                            cancelled = true
                            return@drag
                        }
                        current = change.position
                        draft = Rect(
                            min(slop.position.x, current.x),
                            min(slop.position.y, current.y),
                            max(slop.position.x, current.x),
                            max(slop.position.y, current.y),
                        )
                        change.consume()
                    }

                    val rect = draft
                    draft = null
                    if (cancelled || rect == null) return@awaitEachGesture

                    // The box may straddle two webtoon pages; it belongs to the page under its
                    // centre, which is also the page whose image has to be cropped for OCR.
                    // Only the current window exists for the controller; anything further away
                    // would create an entry that never shows up in the panel.
                    val targetPage = pageAt(rect.center, anchorPage)
                        .takeIf { kotlin.math.abs(it - anchorPage) <= 1 } ?: anchorPage
                    val boxArea = areaLive(targetPage, content)
                        .takeIf { it.width > 0f && it.height > 0f }
                        ?: areaLive(anchorPage, content)
                    if (boxArea.width <= 0f || boxArea.height <= 0f) return@awaitEachGesture

                    val normalized = NormalizedRect(
                        left = ((rect.left - boxArea.left) / boxArea.width).coerceIn(0f, 1f),
                        top = ((rect.top - boxArea.top) / boxArea.height).coerceIn(0f, 1f),
                        right = ((rect.right - boxArea.left) / boxArea.width).coerceIn(0f, 1f),
                        bottom = ((rect.bottom - boxArea.top) / boxArea.height).coerceIn(0f, 1f),
                    ).clampToUnit()

                    // Split the drawn box by the page areas it covers. A bubble straddling a
                    // strip page boundary must be OCR-read from BOTH pages and joined, or half
                    // of the dialogue is lost for good.
                    val parts = ArrayList<Pair<Int, NormalizedRect>>()
                    for (candidate in (targetPage - 1)..(targetPage + 1)) {
                        if (candidate < 0) continue
                        val pageArea = areaLive(candidate, content)
                            .takeIf { it.width > 0f && it.height > 0f } ?: continue
                        val l = maxOf(rect.left, pageArea.left)
                        val t = maxOf(rect.top, pageArea.top)
                        val r = minOf(rect.right, pageArea.right)
                        val b = minOf(rect.bottom, pageArea.bottom)
                        if (r <= l || b <= t) continue
                        // Slivers on the neighbouring page are noise; a real straddle covers it.
                        val draftArea = (rect.right - rect.left) * (rect.bottom - rect.top)
                        if (candidate != targetPage && (r - l) * (b - t) < draftArea * 0.08f) continue
                        parts.add(
                            candidate to NormalizedRect(
                                left = ((l - pageArea.left) / pageArea.width).coerceIn(0f, 1f),
                                top = ((t - pageArea.top) / pageArea.height).coerceIn(0f, 1f),
                                right = ((r - pageArea.left) / pageArea.width).coerceIn(0f, 1f),
                                bottom = ((b - pageArea.top) / pageArea.height).coerceIn(0f, 1f),
                            ).clampToUnit(),
                        )
                    }

                    // No minimum size: the user's box is the only signal we have, and a hard
                    // threshold rejected legitimate small bubbles.
                    if (parts.size >= 2) {
                        controller.addStraddlingBox(parts)
                    } else if (normalized.area >= FULL_PAGE_RATIO) {
                        controller.showNotice("请分别框选气泡")
                    } else {
                        controller.addBox(normalized, targetPage)
                    }
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Draw-phase read: invalidates this canvas every frame while the panel is open.
            val tick = geometryTick.intValue
            if (interacting) return@Canvas
            // The anchor follows the reader's own page callbacks (ReaderActivity feeds
            // onPageChanged). The overlay used to sync it per frame to the page owning the
            // viewport's top edge, but the reader already reports a center page whose ±1 scan
            // window covers that edge — two sources of truth only made the anchor ping-pong
            // between windows, which flashed earlier pages' boxes over the page on screen.

            // Every box is placed against its own page's live rect; there is no single "current
            // area" to gate the whole canvas on any more, since one page can be off screen while
            // its neighbour's boxes are still drawn.

            // Full-page detection results: dashed hint boxes the user can tap. Each region is
            // drawn on its own page, so the previous and next strip page stay aligned too.
            state.regions.filterNot { it.consumed }.forEach { region ->
                val regionArea = areaOf(region.pageIndex, size)
                if (regionArea.width <= 0f) return@forEach
                val rect = rectOf(region.rect, regionArea)
                drawRect(
                    color = Color(0xFF4DB6AC).copy(alpha = 0.10f),
                    topLeft = rect.topLeft,
                    size = rect.size,
                )
                drawRect(
                    color = Color(0xFF4DB6AC).copy(alpha = 0.75f),
                    topLeft = rect.topLeft,
                    size = rect.size,
                    style = Stroke(width = 1.5f),
                )
            }

            state.entries.forEach { entry ->
                val entryArea = areaOf(entry.pageIndex, size)
                if (entryArea.width <= 0f) return@forEach
                val color = when {
                    entry.isBusy -> Color(0xFFFFB74D)
                    entry.error != null -> Color(0xFFE57373)
                    else -> Color(0xFF4DB6AC)
                }
                val rect = entryRect(entry, entryArea)
                drawRect(color = color.copy(alpha = 0.12f), topLeft = rect.topLeft, size = rect.size)
                drawRect(color = color, topLeft = rect.topLeft, size = rect.size, style = Stroke(width = 2f))

                // A bubble straddling a strip page boundary keeps ONE entry but its outline
                // continues on the neighbouring page; without this half the box read as broken.
                val extraArea: Rect? = run {
                    val extra = entry.extraRect ?: return@run null
                    val page = entry.extraPageIndex ?: return@run null
                    val area = areaOf(page, size)
                    if (area.width <= 0f || area.height <= 0f) return@run null
                    rectOf(extra, area)
                }
                extraArea?.let { extra ->
                    drawRect(color = color.copy(alpha = 0.12f), topLeft = extra.topLeft, size = extra.size)
                    drawRect(color = color, topLeft = extra.topLeft, size = extra.size, style = Stroke(width = 2f))
                }

                val center = Offset(rect.right, rect.top)
                drawCircle(color = Color(0xCC1E1E1E), radius = deleteRadius, center = center)
                drawLine(
                    color = Color.White,
                    start = center + Offset(-crossHalf, -crossHalf),
                    end = center + Offset(crossHalf, crossHalf),
                    strokeWidth = 1.5f,
                )
                drawLine(
                    color = Color.White,
                    start = center + Offset(crossHalf, -crossHalf),
                    end = center + Offset(-crossHalf, crossHalf),
                    strokeWidth = 1.5f,
                )
            }

            draft?.let { rect ->
                drawRect(
                    color = Color(0xFF80CBC4).copy(alpha = 0.15f),
                    topLeft = rect.topLeft,
                    size = rect.size,
                )
                drawRect(
                    color = Color(0xFF80CBC4),
                    topLeft = rect.topLeft,
                    size = rect.size,
                    style = Stroke(width = 2f),
                )
            }
        }

        if (state.scanning) {
            Box(
                modifier = Modifier
                    .padding(12.dp)
                    .background(Color(0xCC1E1E1E), MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(text = "识别整页中…", color = Color.White, fontSize = 11.sp)
            }
        }
    }
}

private val FULL_PAGE_RATIO = 0.9f

/**
 * Window position of the overlay, kept outside snapshot state.
 *
 * The pointer handler reads it when a finger lands. Snapshot state read from a gesture coroutine
 * can be pinned to the snapshot the gesture started in, which is fine for a value that never
 * changes and wrong for one the reader moves whenever the panel resizes.
 */
private class WindowOrigin {
    var value: Offset = Offset.Zero
}

/** Height/width above which the page is treated as a long strip rather than a page. */
private const val PAGE_LIKE_RATIO = 2f

/** Visual size of the delete cross: 40% of the previous 22dp marker. */
private const val DELETE_RADIUS_DP = 8.8f
private const val CROSS_HALF_DP = 2.4f

internal fun fitRect(content: Size, image: Pair<Int, Int>): Rect {
    if (image.first <= 0 || image.second <= 0) return Rect.Zero
    val scale = min(content.width / image.first, content.height / image.second)
    val width = image.first * scale
    val height = image.second * scale
    val left = (content.width - width) / 2f
    val top = (content.height - height) / 2f
    return Rect(left, top, left + width, top + height)
}

/**
 * Prefers the rectangle published by the page view; falls back to a centred contain fit until the
 * view has reported one.
 */
private fun imageArea(
    content: Size,
    geometry: android.graphics.RectF?,
    origin: Offset,
    pageSize: Pair<Int, Int>?,
): Rect {
    if (geometry != null && geometry.width() > 0f && geometry.height() > 0f) {
        return Rect(
            geometry.left - origin.x,
            geometry.top - origin.y,
            geometry.right - origin.x,
            geometry.bottom - origin.y,
        )
    }
    return pageSize?.let { fitRect(content, it) } ?: Rect.Zero
}

private fun rectOf(normalized: NormalizedRect, area: Rect): Rect = Rect(
    area.left + normalized.left * area.width,
    area.top + normalized.top * area.height,
    area.left + normalized.right * area.width,
    area.top + normalized.bottom * area.height,
)

private fun entryRect(entry: TranslationEntry, area: Rect): Rect = rectOf(entry.rect, area)

private fun hitDeleteCross(
    point: Offset,
    entries: List<TranslationEntry>,
    content: Size,
    areaForPage: (Int, Size) -> Rect,
    radius: Float,
): Long? {
    // Merged boxes cluster, so several crosses can overlap: the closest one wins, not the
    // first in list order, and the touch target is twice the drawn size.
    var bestId: Long? = null
    var bestDistance = Float.MAX_VALUE
    entries.forEach { entry ->
        val area = areaForPage(entry.pageIndex, content)
        // A page with no geometry collapses to Rect.Zero, whose top-right corner sits at the
        // canvas origin — close enough to a touch in the corner to look like a hit.
        if (area.width <= 0f || area.height <= 0f) return@forEach
        val rect = entryRect(entry, area)
        val distance = (point - Offset(rect.right, rect.top)).getDistance()
        if (distance <= radius * 2f && distance < bestDistance) {
            bestId = entry.id
            bestDistance = distance
        }
    }
    return bestId
}

private fun hitBox(
    point: Offset,
    entries: List<TranslationEntry>,
    content: Size,
    areaForPage: (Int, Size) -> Rect,
): Long? = entries.lastOrNull { entry ->
    val mainArea = areaForPage(entry.pageIndex, content)
    val hitMain = mainArea.width > 0f && mainArea.height > 0f &&
        entryRect(entry, mainArea).contains(point)
    val hitExtra = entry.extraRect?.let { extra ->
        val extraArea = entry.extraPageIndex?.let { areaForPage(it, content) }
        extraArea != null && extraArea.width > 0f && extraArea.height > 0f &&
            rectOf(extra, extraArea).contains(point)
    } ?: false
    hitMain || hitExtra
}?.id
