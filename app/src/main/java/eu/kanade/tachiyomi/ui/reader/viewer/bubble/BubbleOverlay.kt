package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.scale
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import ca.mpreg.imagedecoder.ImageDecoder
import java.io.InputStream

/**
 * The bubbles of a page, ready to draw.
 *
 * @property cropOrigin where the image the view shows starts in the whole page image.
 */
class PageBubbles(
    val cropOrigin: Point,
    val overlays: List<BubbleOverlay>,
)

/** A [bubble] with its blurred image and laid out translation, drawn in image pixels. */
class BubbleOverlay(
    val bubble: SpeechBubble,
    private val blurred: Bitmap,
) {
    var isShown = false

    private val width = bubble.bounds.width()
    private val height = bubble.bounds.height()

    private val area = RectF(0f, 0f, width.toFloat(), height.toFloat())
    private val outline = Path().apply {
        val radius = minOf(width, height) * CORNER_FRACTION
        addRoundRect(area, radius, radius, Path.Direction.CW)
    }
    private val blurPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val padding = minOf(width, height) * PADDING_FRACTION
    private val text = layoutText()

    /** Draws with the top left corner of the bubble at the origin of [canvas]. */
    fun draw(canvas: Canvas) {
        canvas.withClip(outline) {
            drawBitmap(blurred, null, area, blurPaint)
            drawColor(TEXT_BACKDROP)
        }
        canvas.withTranslation(padding, (height - text.height) / 2f) {
            text.draw(this)
        }
    }

    /** The translation at the largest size that fits the bubble. */
    private fun layoutText(): StaticLayout {
        val textWidth = (width - 2 * padding).toInt().coerceAtLeast(1)
        val textHeight = height - 2 * padding
        var textSize = height * MAX_TEXT_FRACTION
        var layout = layoutText(textSize, textWidth)
        while (layout.height > textHeight && textSize > 1f) {
            textSize *= TEXT_SHRINK_STEP
            layout = layoutText(textSize, textWidth)
        }
        return layout
    }

    private fun layoutText(size: Float, textWidth: Int): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = size
        }
        return StaticLayout.Builder
            .obtain(bubble.translation, 0, bubble.translation.length, paint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
    }
}

/**
 * Finds the bubbles of the page image in [image] and decodes what their overlays need.
 *
 * @param cropBorders whether the view shows the image with its borders cropped.
 */
fun loadPageBubbles(image: InputStream, cropBorders: Boolean): PageBubbles {
    return ImageDecoder.open(image).use { decoder ->
        val overlays = fakeSpeechBubbles(decoder.width, decoder.height)
            .filterNot { it.bounds.isEmpty }
            .map { BubbleOverlay(it, decodeBlurred(decoder, it.bounds)) }
        val cropOrigin = if (cropBorders) findCropOrigin(decoder) else Point()
        PageBubbles(cropOrigin, overlays)
    }
}

/** The part of the image in [bounds], so small that stretching it back to its size blurs it. */
private fun decodeBlurred(decoder: ImageDecoder, bounds: Rect): Bitmap {
    val longestSide = maxOf(bounds.width(), bounds.height())
    val sampleSize = (longestSide / DECODED_PIXELS).coerceAtLeast(1)
    var bitmap = decoder.decodeToBitmap(bounds, sampleSize)
    // Filtering averages neighbouring pixels only when halving: a bigger step skips some
    while (maxOf(bitmap.width, bitmap.height) > BLURRED_PIXELS) {
        bitmap = bitmap.scale((bitmap.width / 2).coerceAtLeast(1), (bitmap.height / 2).coerceAtLeast(1))
    }
    return bitmap
}

private const val DECODED_PIXELS = 256
private const val BLURRED_PIXELS = 16

private const val CORNER_FRACTION = 0.3f
private const val PADDING_FRACTION = 0.1f
private const val MAX_TEXT_FRACTION = 0.3f
private const val TEXT_SHRINK_STEP = 0.9f
private const val TEXT_BACKDROP = 0xB3FFFFFF.toInt()
