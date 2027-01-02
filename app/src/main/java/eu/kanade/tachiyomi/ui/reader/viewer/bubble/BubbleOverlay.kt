package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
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

/** Hides the text of [bubble] and shows [translation] in its place, drawn in image pixels. */
class BubbleOverlay(
    val bubble: SpeechBubble,
    private val translation: String,
    private val cover: TextCover,
) {
    var isShown = false

    private val coverPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val coverArea = RectF(cover.area).apply {
        offset(-bubble.bounds.left.toFloat(), -bubble.bounds.top.toFloat())
    }

    // The bounds of a bubble include its corners and tail, where text would run over the outline
    private val textArea = RectF(
        between(bubble.textBounds.left, bubble.bounds.left) - bubble.bounds.left,
        between(bubble.textBounds.top, bubble.bounds.top) - bubble.bounds.top,
        between(bubble.textBounds.right, bubble.bounds.right) - bubble.bounds.left,
        between(bubble.textBounds.bottom, bubble.bounds.bottom) - bubble.bounds.top,
    )
    private val text = layoutText()

    /** Draws with the top left corner of the bubble at the origin of [canvas]. */
    fun draw(canvas: Canvas) {
        canvas.drawBitmap(cover.bitmap, null, coverArea, coverPaint)
        canvas.withTranslation(textArea.left, textArea.centerY() - text.height / 2f) {
            text.draw(this)
        }
    }

    /** The translation at the largest size that fits the bubble. */
    private fun layoutText(): StaticLayout {
        var textSize = textArea.height() * MAX_TEXT_FRACTION
        var layout = layoutText(textSize)
        while ((layout.height > textArea.height() || layout.breaksWords()) && textSize > 1f) {
            textSize *= TEXT_SHRINK_STEP
            layout = layoutText(textSize)
        }
        return layout
    }

    private fun between(textEdge: Int, bubbleEdge: Int) = textEdge + (bubbleEdge - textEdge) * TEXT_GROWTH

    private fun StaticLayout.breaksWords(): Boolean =
        (1..<lineCount).any { line -> !text[getLineStart(line) - 1].isWhitespace() }

    private fun layoutText(size: Float): StaticLayout {
        val isDarkBubble = ColorUtils.calculateLuminance(cover.bubbleColor) < DARK_LUMINANCE
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isDarkBubble) Color.WHITE else Color.BLACK
            textSize = size
        }
        return StaticLayout.Builder
            .obtain(translation, 0, translation.length, paint, textArea.width().toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
    }
}

/**
 * @property bitmap hides the text when drawn over [area] of the page image.
 */
class TextCover(
    val bitmap: Bitmap,
    val area: Rect,
    val bubbleColor: Int,
)

/**
 * Finds the bubbles of the page image in [image] and prepares their overlays.
 *
 * @param cropBorders whether the view shows the image with its borders cropped.
 */
suspend fun loadPageBubbles(
    image: InputStream,
    cropBorders: Boolean,
    detector: SpeechBubbleDetector,
): PageBubbles {
    return ImageDecoder.open(image).use { decoder ->
        val sampleSize = (minOf(decoder.width, decoder.height) / DECODED_PIXELS).coerceAtLeast(1)
        val page = decoder.decodeToBitmap(null, sampleSize)
        val overlays = detector.detect(page, decoder.width, decoder.height)
            .map { bubble -> BubbleOverlay(bubble, PLACEHOLDER, coverText(page, bubble, sampleSize)) }
        val cropOrigin = if (cropBorders && overlays.isNotEmpty()) findCropOrigin(decoder) else Point()
        PageBubbles(cropOrigin, overlays)
    }
}

/**
 * @param page the page image, shrunk by [sampleSize].
 */
private fun coverText(page: Bitmap, bubble: SpeechBubble, sampleSize: Int): TextCover {
    val shown = Rect(bubble.bounds).apply { union(bubble.textBounds) }
    val left = (shown.left / sampleSize).coerceAtMost(page.width - 1)
    val top = (shown.top / sampleSize).coerceAtMost(page.height - 1)
    val width = (shown.width() / sampleSize).coerceIn(1, page.width - left)
    val height = (shown.height() / sampleSize).coerceIn(1, page.height - top)

    val pixels = IntArray(width * height)
    page.getPixels(pixels, 0, width, left, top, width, height)
    val text = PixelArea(
        left = bubble.textBounds.left / sampleSize - left,
        top = bubble.textBounds.top / sampleSize - top,
        right = bubble.textBounds.right / sampleSize - left,
        bottom = bubble.textBounds.bottom / sampleSize - top,
    )
    val erased = eraseText(pixels, width, text)

    val bitmap = createBitmap(width, height)
    bitmap.setPixels(erased.pixels, 0, width, 0, 0, width, height)
    val area = Rect(
        left * sampleSize,
        top * sampleSize,
        (left + width) * sampleSize,
        (top + height) * sampleSize,
    )
    return TextCover(bitmap, area, erased.bubbleColor)
}

// Shown until bubbles are translated
private const val PLACEHOLDER = "English goes here"

private const val DECODED_PIXELS = 1280

private const val DARK_LUMINANCE = 0.2

// How far the translation may grow from the original text towards the outline
private const val TEXT_GROWTH = 0.2f
private const val MAX_TEXT_FRACTION = 0.3f
private const val TEXT_SHRINK_STEP = 0.9f
