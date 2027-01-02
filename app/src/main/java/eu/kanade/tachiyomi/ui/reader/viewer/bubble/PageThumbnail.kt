package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * A page small enough to compare with many others.
 *
 * @property brightness of each pixel, [WIDTH] by [HEIGHT].
 */
class PageThumbnail(private val brightness: FloatArray) {

    /** How [other] has to be scaled and moved to look the most like this page. */
    fun align(other: PageThumbnail): PageAlignment {
        var best = PageAlignment(score = -1f, scale = 1f, moveX = 0f, moveY = 0f)
        for (scale in SCALES) {
            for (moveY in -MAX_MOVE..MAX_MOVE) {
                for (moveX in -MAX_MOVE..MAX_MOVE) {
                    val score = similarity(other, scale, moveX, moveY)
                    if (score > best.score) {
                        best = PageAlignment(score, scale, moveX.toFloat() / WIDTH, moveY.toFloat() / HEIGHT)
                    }
                }
            }
        }
        return best
    }

    /** The correlation of the pixels both pages cover, which ignores how dark or faded a scan is. */
    private fun similarity(other: PageThumbnail, scale: Float, moveX: Int, moveY: Int): Float {
        var count = 0
        var sum = 0f
        var otherSum = 0f
        var squares = 0f
        var otherSquares = 0f
        var products = 0f
        for (y in 0..<HEIGHT) {
            val otherY = ((y + 0.5f - moveY - HEIGHT / 2f) / scale + HEIGHT / 2f - 0.5f).roundToInt()
            if (otherY !in 0..<HEIGHT) continue
            for (x in 0..<WIDTH) {
                val otherX = ((x + 0.5f - moveX - WIDTH / 2f) / scale + WIDTH / 2f - 0.5f).roundToInt()
                if (otherX !in 0..<WIDTH) continue
                val value = brightness[y * WIDTH + x]
                val otherValue = other.brightness[otherY * WIDTH + otherX]
                count++
                sum += value
                otherSum += otherValue
                squares += value * value
                otherSquares += otherValue * otherValue
                products += value * otherValue
            }
        }
        val variance = squares - sum * sum / count
        val otherVariance = otherSquares - otherSum * otherSum / count
        // A blank page looks like nothing in particular
        if (variance < MIN_VARIANCE || otherVariance < MIN_VARIANCE) return 0f
        return (products - sum * otherSum / count) / sqrt(variance * otherVariance)
    }

    companion object {
        const val WIDTH = 32
        const val HEIGHT = 48
    }
}

/**
 * @property score from -1 to 1, where 1 is the same picture.
 * @property scale around the centre of the page.
 * @property moveX as a fraction of the page's width.
 * @property moveY as a fraction of the page's height.
 */
data class PageAlignment(val score: Float, val scale: Float, val moveX: Float, val moveY: Float) {

    /** Where [area] of a page with [width] and [height] is on the page it was aligned with. */
    fun apply(area: PixelArea, width: Int, height: Int, targetWidth: Int, targetHeight: Int): PixelArea {
        fun x(value: Int) = (((value.toFloat() / width - 0.5f) * scale + 0.5f + moveX) * targetWidth).roundToInt()
        fun y(value: Int) = (((value.toFloat() / height - 0.5f) * scale + 0.5f + moveY) * targetHeight).roundToInt()
        return PixelArea(x(area.left), y(area.top), x(area.right), y(area.bottom))
    }
}

private val SCALES = floatArrayOf(1f, 0.95f, 1.05f, 0.9f, 1.1f)
private const val MAX_MOVE = 4
private const val MIN_VARIANCE = 1000f
