// Adapted from https://github.com/tachiyomiorg/image-decoder
// Copyright tachiyomiorg image-decoder contributors, MPL-2.0

package eu.kanade.tachiyomi.data.coil

import kotlin.math.round

/**
 * Finds the white or black borders the crop borders setting cuts, like the old image decoder did.
 * [luma] holds one value per pixel in 0..255, row by row.
 */
internal object BorderCrop {

    /** A line counts as having content when this share of it is filled. */
    private const val FILLED_RATIO_LIMIT = 0.0025

    /** The closer to 1, the less content is cropped. */
    private const val THRESHOLD = 0.75
    private const val THRESHOLD_FOR_BLACK = (255.0 * THRESHOLD).toInt()
    private const val THRESHOLD_FOR_WHITE = (255.0 - 255.0 * THRESHOLD).toInt()

    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int)

    /** The content inside the borders, or null when there is nothing to cut. */
    fun find(luma: IntArray, width: Int, height: Int): Bounds? {
        require(luma.size == width * height) { "luma size does not match ${width}x$height" }
        if (width < 3 || height < 3) return null

        val top = findTop(luma, width, height)
        val bottom = findBottom(luma, width, height)
        if (top >= bottom) return null

        val left = findLeft(luma, width, height, top, bottom)
        val right = findRight(luma, width, height, top, bottom)
        if (left >= right) return null

        if (left == 0 && top == 0 && right == width && bottom == height) return null
        return Bounds(left, top, right, bottom)
    }

    private fun isBlack(pixel: Int) = pixel < THRESHOLD_FOR_BLACK

    private fun isWhite(pixel: Int) = pixel > THRESHOLD_FOR_WHITE

    /** A border is mixed when both its white and black samples pass the filled limit. */
    private fun isMixed(white: Int, black: Int, filledLimit: Int) = white > filledLimit && black > filledLimit

    private fun findTop(luma: IntArray, width: Int, height: Int): Int {
        val filledLimit = round(width * FILLED_RATIO_LIMIT / 2).toInt()

        var white = 0
        var black = 0
        var x = 0
        while (x < width) {
            val pixel = luma[x]
            if (isBlack(pixel)) {
                black++
            } else if (isWhite(pixel)) {
                white++
            }
            x += 2
        }
        if (isMixed(white, black, filledLimit)) return 0
        val detectBlack = black <= filledLimit

        for (y in 1 until height) {
            var filled = 0
            x = 0
            while (x < width) {
                val pixel = luma[y * width + x]
                if (if (detectBlack) isBlack(pixel) else isWhite(pixel)) filled++
                x += 2
            }
            if (filled > filledLimit) return y
        }
        return 0
    }

    private fun findBottom(luma: IntArray, width: Int, height: Int): Int {
        val filledLimit = round(width * FILLED_RATIO_LIMIT / 2).toInt()
        val lastY = height - 1

        var white = 0
        var black = 0
        var x = 0
        while (x < width) {
            val pixel = luma[lastY * width + x]
            if (isBlack(pixel)) {
                black++
            } else if (isWhite(pixel)) {
                white++
            }
            x += 2
        }
        if (isMixed(white, black, filledLimit)) return height
        val detectBlack = black <= filledLimit

        for (y in height - 2 downTo 1) {
            var filled = 0
            x = 0
            while (x < width) {
                val pixel = luma[y * width + x]
                if (if (detectBlack) isBlack(pixel) else isWhite(pixel)) filled++
                x += 2
            }
            if (filled > filledLimit) return y + 1
        }
        return height
    }

    private fun findLeft(luma: IntArray, width: Int, height: Int, top: Int, bottom: Int): Int {
        val filledLimit = round(height * FILLED_RATIO_LIMIT / 2).toInt()

        var white = 0
        var black = 0
        var y = top
        while (y < bottom) {
            val pixel = luma[y * width]
            if (isBlack(pixel)) {
                black++
            } else if (isWhite(pixel)) {
                white++
            }
            y += 2
        }
        if (isMixed(white, black, filledLimit)) return 0
        val detectBlack = black <= filledLimit

        for (x in 1 until width) {
            var filled = 0
            y = top
            while (y < bottom) {
                val pixel = luma[y * width + x]
                if (if (detectBlack) isBlack(pixel) else isWhite(pixel)) filled++
                y += 2
            }
            if (filled > filledLimit) return x
        }
        return 0
    }

    private fun findRight(luma: IntArray, width: Int, height: Int, top: Int, bottom: Int): Int {
        val filledLimit = round(height * FILLED_RATIO_LIMIT / 2).toInt()
        val lastX = width - 1

        var white = 0
        var black = 0
        var y = top
        while (y < bottom) {
            val pixel = luma[y * width + lastX]
            if (isBlack(pixel)) {
                black++
            } else if (isWhite(pixel)) {
                white++
            }
            y += 2
        }
        if (isMixed(white, black, filledLimit)) return width
        val detectBlack = black <= filledLimit

        for (x in width - 2 downTo 1) {
            var filled = 0
            y = top
            while (y < bottom) {
                val pixel = luma[y * width + x]
                if (if (detectBlack) isBlack(pixel) else isWhite(pixel)) filled++
                y += 2
            }
            if (filled > filledLimit) return x + 1
        }
        return width
    }
}
