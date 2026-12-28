package eu.kanade.tachiyomi.ui.reader.viewer

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.AnimationUtils
import mihon.core.translation.TranslatedArea

/**
 * The translations over the page in [view], which fade in as they're added.
 */
class TranslationOverlay(private val view: View) {

    private data class ShownArea(val area: TranslatedArea, val addedAt: Long)

    private val shownAreas = mutableListOf<ShownArea>()
    private val target = RectF()

    fun add(area: TranslatedArea) {
        // A translation that was interrupted starts with what's already here
        if (shownAreas.any { it.area.left == area.left && it.area.top == area.top }) return
        shownAreas += ShownArea(area, AnimationUtils.currentAnimationTimeMillis())
        view.invalidate()
    }

    fun clear() {
        if (shownAreas.isEmpty()) return
        shownAreas.clear()
        view.invalidate()
    }

    /** Draws over a page that's [width] wide on the [canvas], with its top left corner at [left], [top]. */
    fun draw(canvas: Canvas, left: Float, top: Float, width: Float, paint: Paint) {
        val now = AnimationUtils.currentAnimationTimeMillis()
        shownAreas.forEach { (area, addedAt) ->
            val scale = width / area.pageWidth
            target.set(0f, 0f, area.image.width * scale, area.image.height * scale)
            target.offset(left + area.left * scale, top + area.top * scale)
            paint.alpha = (255 * (now - addedAt) / FADE_MILLIS).coerceIn(0, 255).toInt()
            canvas.drawBitmap(area.image, null, target, paint)
        }
        paint.alpha = 255
        if (shownAreas.any { now - it.addedAt < FADE_MILLIS }) view.postInvalidateOnAnimation()
    }
}

private const val FADE_MILLIS = 250L
