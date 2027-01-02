package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import kotlin.math.abs

/** An area of pixels: [left] and [top] are inside it, [right] and [bottom] are not. */
data class PixelArea(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    fun contains(x: Int, y: Int) = x in left..<right && y in top..<bottom

    /** Moves every edge outwards by [x] and [y], or inwards when they are negative. */
    fun grow(x: Int, y: Int) = PixelArea(left - x, top - y, right + x, bottom + y)
}

/**
 * @property pixels what to draw over the image to hide the text, transparent everywhere else.
 * @property bubbleColor the colour around the text.
 */
class ErasedText(val pixels: IntArray, val bubbleColor: Int)

/**
 * Covers the lettering in [text] with the colour around it, and leaves the bubble's outline and the art alone.
 *
 * @param pixels the colours of an image [width] pixels wide that the bubble fills.
 */
fun eraseText(pixels: IntArray, width: Int, text: PixelArea): ErasedText {
    val height = pixels.size / width
    // The detected box can cut off the outermost strokes
    val margin = maxOf(MIN_MARGIN, (minOf(text.width, text.height) * MARGIN_FRACTION).toInt())
    val textWithMargin = text.grow(margin, margin)
    // The outline runs along the edges of the image, so nothing past halfway there is a letter
    val lettersReach = PixelArea(
        left = text.left - minOf(2 * margin, text.left / 2),
        top = text.top - minOf(2 * margin, text.top / 2),
        right = text.right + minOf(2 * margin, (width - text.right) / 2),
        bottom = text.bottom + minOf(2 * margin, (height - text.bottom) / 2),
    )
    val core = text.grow(
        x = -(text.width * CORE_INSET_FRACTION).toInt(),
        y = -(text.height * CORE_INSET_FRACTION).toInt(),
    )

    val bubbleColor = mostCommonColor(pixels, width, textWithMargin)
    val isInk = BooleanArray(pixels.size) { difference(pixels[it], bubbleColor) > INK_DIFFERENCE }

    val erased = BooleanArray(pixels.size)
    val kept = BooleanArray(pixels.size)
    forEachShape(isInk, width) { shape, count, area ->
        val isAtEdge = area.left == 0 || area.top == 0 || area.right == width || area.bottom == height
        val isAroundText = area.contains(core.left, core.top) && area.contains(core.right - 1, core.bottom - 1)
        val isLetter = !isAtEdge &&
            !isAroundText &&
            lettersReach.contains(area.left, area.top) &&
            lettersReach.contains(area.right - 1, area.bottom - 1)
        for (i in 0..<count) {
            val pixel = shape[i]
            // A letter that touches the outline is one shape with it
            val isErased = isLetter || core.contains(pixel % width, pixel / width)
            (if (isErased) erased else kept)[pixel] = true
        }
    }

    // The soft edges of the letters are too faint to count as ink
    val covered = spread(erased, width, height, SOFT_EDGE)
    val protected = spread(kept, width, height, 1)
    val cover = IntArray(pixels.size) { if (covered[it] && !protected[it]) bubbleColor else 0 }
    return ErasedText(cover, bubbleColor)
}

private fun mostCommonColor(pixels: IntArray, width: Int, area: PixelArea): Int {
    val height = pixels.size / width
    val columns = area.left.coerceAtLeast(0)..<area.right.coerceAtMost(width)
    val rows = area.top.coerceAtLeast(0)..<area.bottom.coerceAtMost(height)

    // Close colours are counted together, by the upper 4 bits of each channel
    val groupSizes = IntArray(1 shl 12)
    for (y in rows) for (x in columns) groupSizes[colorGroup(pixels[y * width + x])]++
    val group = groupSizes.indices.maxBy { groupSizes[it] }

    var red = 0L
    var green = 0L
    var blue = 0L
    for (y in rows) {
        for (x in columns) {
            val color = pixels[y * width + x]
            if (colorGroup(color) != group) continue
            red += color.red
            green += color.green
            blue += color.blue
        }
    }
    val size = groupSizes[group].coerceAtLeast(1)
    return OPAQUE or ((red / size).toInt() shl 16) or ((green / size).toInt() shl 8) or (blue / size).toInt()
}

private fun colorGroup(color: Int) =
    (color.red shr 4 shl 8) or (color.green shr 4 shl 4) or (color.blue shr 4)

private fun difference(first: Int, second: Int) = maxOf(
    abs(first.red - second.red),
    abs(first.green - second.green),
    abs(first.blue - second.blue),
)

private val Int.red get() = this shr 16 and 0xFF
private val Int.green get() = this shr 8 and 0xFF
private val Int.blue get() = this and 0xFF

/**
 * Calls [onShape] for every group of touching ink pixels: an array that starts with the positions of its pixels, how
 * many there are, and the area they span. The array is reused for the next shape.
 */
private fun forEachShape(isInk: BooleanArray, width: Int, onShape: (IntArray, Int, PixelArea) -> Unit) {
    val height = isInk.size / width
    val isSeen = BooleanArray(isInk.size)
    val shape = IntArray(isInk.size)
    for (start in isInk.indices) {
        if (!isInk[start] || isSeen[start]) continue
        isSeen[start] = true
        shape[0] = start
        var count = 1
        var next = 0
        var left = width
        var top = height
        var right = 0
        var bottom = 0
        while (next < count) {
            val x = shape[next] % width
            val y = shape[next] / width
            next++
            left = minOf(left, x)
            top = minOf(top, y)
            right = maxOf(right, x + 1)
            bottom = maxOf(bottom, y + 1)
            forEachNeighbour(x, y, width, height, distance = 1) { neighbour ->
                if (isInk[neighbour] && !isSeen[neighbour]) {
                    isSeen[neighbour] = true
                    shape[count++] = neighbour
                }
            }
        }
        onShape(shape, count, PixelArea(left, top, right, bottom))
    }
}

/** The pixels that are set in [pixels] or within [distance] of one that is. */
private fun spread(pixels: BooleanArray, width: Int, height: Int, distance: Int): BooleanArray {
    val result = BooleanArray(pixels.size)
    for (pixel in pixels.indices) {
        if (pixels[pixel]) {
            forEachNeighbour(pixel % width, pixel / width, width, height, distance) { result[it] = true }
        }
    }
    return result
}

private inline fun forEachNeighbour(
    x: Int,
    y: Int,
    width: Int,
    height: Int,
    distance: Int,
    action: (Int) -> Unit,
) {
    for (row in maxOf(0, y - distance)..minOf(height - 1, y + distance)) {
        for (column in maxOf(0, x - distance)..minOf(width - 1, x + distance)) {
            action(row * width + column)
        }
    }
}

private const val OPAQUE = 0xFF shl 24

private const val INK_DIFFERENCE = 40
private const val SOFT_EDGE = 2

private const val MIN_MARGIN = 6
private const val MARGIN_FRACTION = 0.15f
private const val CORE_INSET_FRACTION = 0.1f
