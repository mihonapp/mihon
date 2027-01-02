package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import android.graphics.Bitmap
import androidx.core.graphics.scale
import ca.mpreg.imagedecoder.ImageDecoder

/**
 * A decoded page image.
 *
 * @property bitmap the image, shrunk by [sampleSize].
 * @property width of the whole image, in pixels.
 * @property height of the whole image, in pixels.
 */
class PageBitmap private constructor(
    val bitmap: Bitmap,
    private val sampleSize: Int,
    val width: Int,
    val height: Int,
) {

    fun thumbnail(): PageThumbnail {
        var small = bitmap
        // Filtering averages neighbouring pixels only when halving: a bigger step skips some
        while (small.width >= 2 * PageThumbnail.WIDTH && small.height >= 2 * PageThumbnail.HEIGHT) {
            small = small.scale(small.width / 2, small.height / 2)
        }
        val pixels = IntArray(PageThumbnail.WIDTH * PageThumbnail.HEIGHT)
        small.scale(PageThumbnail.WIDTH, PageThumbnail.HEIGHT)
            .getPixels(pixels, 0, PageThumbnail.WIDTH, 0, 0, PageThumbnail.WIDTH, PageThumbnail.HEIGHT)
        val brightness = FloatArray(pixels.size) { index ->
            val color = pixels[index]
            0.299f * (color shr 16 and 0xFF) + 0.587f * (color shr 8 and 0xFF) + 0.114f * (color and 0xFF)
        }
        return PageThumbnail(brightness)
    }

    /** The part of the image that shows [bubble]. */
    fun cut(bubble: SpeechBubble): BubbleCut {
        val shown = bubble.bounds.union(bubble.textBounds)
        val left = (shown.left / sampleSize).coerceAtMost(bitmap.width - 1)
        val top = (shown.top / sampleSize).coerceAtMost(bitmap.height - 1)
        val cutWidth = (shown.width / sampleSize).coerceIn(1, bitmap.width - left)
        val cutHeight = (shown.height / sampleSize).coerceIn(1, bitmap.height - top)

        val pixels = IntArray(cutWidth * cutHeight)
        bitmap.getPixels(pixels, 0, cutWidth, left, top, cutWidth, cutHeight)
        return BubbleCut(
            pixels = pixels,
            width = cutWidth,
            text = PixelArea(
                left = bubble.textBounds.left / sampleSize - left,
                top = bubble.textBounds.top / sampleSize - top,
                right = bubble.textBounds.right / sampleSize - left,
                bottom = bubble.textBounds.bottom / sampleSize - top,
            ),
            area = PixelArea(
                left = left * sampleSize,
                top = top * sampleSize,
                right = (left + cutWidth) * sampleSize,
                bottom = (top + cutHeight) * sampleSize,
            ),
        )
    }

    companion object {
        fun decode(decoder: ImageDecoder): PageBitmap {
            val sampleSize = (minOf(decoder.width, decoder.height) / MIN_SIDE).coerceAtLeast(1)
            return PageBitmap(
                bitmap = decoder.decodeToBitmap(null, sampleSize),
                sampleSize = sampleSize,
                width = decoder.width,
                height = decoder.height,
            )
        }
    }
}

/**
 * @property text in pixels of this cut.
 * @property area in pixels of the whole page image.
 */
class BubbleCut(val pixels: IntArray, val width: Int, val text: PixelArea, val area: PixelArea)

private const val MIN_SIDE = 1280
