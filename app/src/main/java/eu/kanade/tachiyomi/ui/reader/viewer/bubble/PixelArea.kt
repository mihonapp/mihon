package eu.kanade.tachiyomi.ui.reader.viewer.bubble

/** An area of pixels: [left] and [top] are inside it, [right] and [bottom] are not. */
data class PixelArea(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2

    val isEmpty get() = width <= 0 || height <= 0
    val size get() = if (isEmpty) 0 else width * height

    fun contains(x: Int, y: Int) = x in left..<right && y in top..<bottom

    /** Moves every edge outwards by [x] and [y], or inwards when they are negative. */
    fun grow(x: Int, y: Int) = PixelArea(left - x, top - y, right + x, bottom + y)

    fun move(x: Int, y: Int) = PixelArea(left + x, top + y, right + x, bottom + y)

    fun intersect(other: PixelArea) = PixelArea(
        left = maxOf(left, other.left),
        top = maxOf(top, other.top),
        right = minOf(right, other.right),
        bottom = minOf(bottom, other.bottom),
    )

    /** The smallest area around both. */
    fun union(other: PixelArea) = PixelArea(
        left = minOf(left, other.left),
        top = minOf(top, other.top),
        right = maxOf(right, other.right),
        bottom = maxOf(bottom, other.bottom),
    )
}
