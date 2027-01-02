package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import androidx.core.graphics.withTranslation
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView

/**
 * Draws [bubbles] with the image itself, so they can't lag behind it while it moves.
 */
@SuppressLint("ViewConstructor")
class BubbleImageView(context: Context) : SubsamplingScaleImageView(context) {

    var bubbles: PageBubbles? = null
        set(value) {
            field = value
            invalidate()
        }

    /** Shows or hides the bubble at [x], [y] of this view, and returns whether there is one. */
    fun toggleBubbleAt(x: Float, y: Float): Boolean {
        val bubbles = bubbles ?: return false
        if (!isReady) return false
        val point = viewToSourceCoord(x, y) ?: return false
        val imageX = (point.x + bubbles.cropOrigin.x).toInt()
        val imageY = (point.y + bubbles.cropOrigin.y).toInt()
        val overlay = bubbles.overlays.firstOrNull { it.bubble.bounds.contains(imageX, imageY) } ?: return false
        overlay.isShown = !overlay.isShown
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bubbles = bubbles ?: return
        if (!isReady) return
        bubbles.overlays.filter { it.isShown }.forEach { overlay ->
            val bounds = overlay.bubble.bounds
            val corner = sourceToViewCoord(
                (bounds.left - bubbles.cropOrigin.x).toFloat(),
                (bounds.top - bubbles.cropOrigin.y).toFloat(),
            ) ?: return
            canvas.withTranslation(corner.x, corner.y) {
                scale(this@BubbleImageView.scale, this@BubbleImageView.scale)
                overlay.draw(this)
            }
        }
    }
}
