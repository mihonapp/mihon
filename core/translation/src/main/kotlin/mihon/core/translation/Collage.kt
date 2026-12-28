package mihon.core.translation

import kotlin.math.max

/** An image of a [width] by [height] put together from [pieces] of a page. */
internal class Collage(val width: Int, val height: Int, val pieces: List<Piece>) {

    /** What's at [source] on the page and at [target] in the collage. */
    data class Piece(val source: Box, val target: Box)

    /** Returns where [box] is on the page, or null if it's between the pieces. */
    fun toPage(box: Box): Box? {
        val piece = pieces.find { it.target.containsCenterOf(box) } ?: return null
        val inside = box.intersect(piece.target)
        val offsetX = piece.source.left - piece.target.left
        val offsetY = piece.source.top - piece.target.top
        return Box(inside.left + offsetX, inside.top + offsetY, inside.right + offsetX, inside.bottom + offsetY)
    }
}

/** Puts [regions] of a [page] next to each other in as small an image as possible. */
internal fun arrangeRegions(regions: List<Box>, page: Box): Collage {
    val merged = mergeRegions(regions.map { it.intersect(page) }).sortedByDescending { it.height }
    val minWidth = roundUpToCells(merged.maxOf { it.width })
    val widths = minWidth..max(minWidth, roundUpToCells(page.width)) step CELL_SIZE
    val collages = widths.map { arrangeInRows(merged, it) } + arrangeInRows(listOf(page), roundUpToCells(page.width))
    return collages.minBy { it.width * it.height }
}

/** Joins regions where that doesn't add more than what they have in common. */
private fun mergeRegions(regions: List<Box>): List<Box> {
    val merged = mutableListOf<Box>()
    regions.forEach { region ->
        var joined = region
        while (true) {
            val other = merged.find { it.union(joined).area <= it.area + joined.area } ?: break
            merged -= other
            joined = joined.union(other)
        }
        merged += joined
    }
    return merged
}

private fun arrangeInRows(regions: List<Box>, width: Int): Collage {
    var left = 0
    var top = 0
    var rowHeight = 0
    val pieces = regions.map { region ->
        if (left + region.width > width) {
            left = 0
            top += rowHeight + GAP
            rowHeight = 0
        }
        val target = Box(left, top, left + region.width, top + region.height)
        left += region.width + GAP
        rowHeight = max(rowHeight, region.height)
        Collage.Piece(region, target)
    }
    return Collage(width, roundUpToCells(top + rowHeight), pieces)
}

private fun roundUpToCells(length: Int) = (length + CELL_SIZE - 1) / CELL_SIZE * CELL_SIZE

/** The model takes images whose sides are multiples of this. */
private const val CELL_SIZE = 32
private const val GAP = 8
