package mihon.core.translation

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * An area of the page in its pixels.
 */
internal data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val area get() = max(width, 0).toLong() * max(height, 0)
    val centerX get() = (left + right) / 2
    val centerY get() = (top + bottom) / 2

    /** How tall the characters of a line of text in this box are, or wide in a vertical one. */
    val thickness get() = min(width, height)

    fun containsCenterOf(other: Box) = other.centerX in left..<right && other.centerY in top..<bottom

    fun intersect(other: Box) = Box(
        left = max(left, other.left),
        top = max(top, other.top),
        right = min(right, other.right),
        bottom = min(bottom, other.bottom),
    )

    fun union(other: Box) = Box(
        left = min(left, other.left),
        top = min(top, other.top),
        right = max(right, other.right),
        bottom = max(bottom, other.bottom),
    )

    fun expand(horizontal: Int, vertical: Int = horizontal) =
        Box(left - horizontal, top - vertical, right + horizontal, bottom + vertical)
}

internal class DetectedArea(val box: Box, val kind: Kind, val score: Float) {
    /** In the order of the detector's classes. */
    enum class Kind { Bubble, TextInBubble, TextOutsideBubble }
}

/**
 * Lines that are read together, in reading order. [bounds] is as far as the translation may reach, and [furigana] are
 * lines that aren't read but have to go with the others. [areaInBubble] is where there's only text, if it's in a bubble.
 */
internal data class TextBlock(
    val lines: List<Box>,
    val furigana: List<Box>,
    val bounds: Box,
    val areaInBubble: Box?,
)

/**
 * The parts of a [width] by [height] page to look at one at a time, as detail is lost when a long strip or a double page
 * is scaled down as a whole. Neighbouring ones overlap, so text on an edge is whole in one of them.
 */
internal fun pageTiles(width: Int, height: Int): List<Box> {
    val page = Box(0, 0, width, height)
    return when {
        height > width * 2 -> tileStarts(height, width * 3 / 2).map {
            Box(0, it, width, min(it + width * 3 / 2, height))
        }
        width > height * 6 / 5 -> tileStarts(width, height * 4 / 5).map {
            Box(it, 0, min(it + height * 4 / 5, width), height)
        }
        else -> listOf(page)
    }
}

/** Spreads as few tiles as it takes evenly, for at least a fifth of each to be in the next. */
private fun tileStarts(length: Int, tileLength: Int): List<Int> {
    val end = length - tileLength
    val stepCount = ceil(end / (tileLength * 0.8f)).toInt()
    return (0..stepCount).map { end * it / stepCount }
}

/**
 * Leaves the largest of the boxes that cover the same text, like a line cut off at the edge of a tile and the whole line.
 */
internal fun mergeOverlappingLines(lines: List<Box>): List<Box> {
    val kept = mutableListOf<Box>()
    lines.sortedByDescending { it.area }.forEach { line ->
        if (kept.none { it.intersect(line).area > line.area / 2 }) kept += line
    }
    return kept
}

/**
 * Leaves the best of the areas found more than once, where text in and outside a bubble counts as the same.
 */
internal fun mergeOverlappingAreas(areas: List<DetectedArea>): List<DetectedArea> {
    val kept = mutableListOf<DetectedArea>()
    areas.sortedByDescending { it.score }.forEach { area ->
        val isDuplicate = kept.any {
            val isSameKind = (it.kind == DetectedArea.Kind.Bubble) == (area.kind == DetectedArea.Kind.Bubble)
            isSameKind && it.box.intersect(area.box).area > min(it.box.area, area.box.area) * 0.6
        }
        if (!isDuplicate) kept += area
    }
    return kept
}

/**
 * Groups [lines] by the text area they're in. Lines in none, which are mostly sound effects and textures, are left out.
 */
internal fun groupLines(lines: List<Box>, areas: List<DetectedArea>, page: Box): List<TextBlock> {
    val (bubbles, texts) = areas.partition { it.kind == DetectedArea.Kind.Bubble }

    val linesByArea = lines.groupBy { line ->
        texts.find { it.box.containsCenterOf(line) } ?: run {
            // The end of a long line can be left out of the text area
            val bubble = bubbles.find { it.box.containsCenterOf(line) }
            texts.find { bubble != null && bubble.box.containsCenterOf(it.box) } ?: bubble
        }
    }
    return linesByArea.mapNotNull { (area, areaLines) ->
        if (area == null) return@mapNotNull null
        val bubble = bubbles
            .filter { it.box.containsCenterOf(area.box) }
            .minByOrNull { it.box.area }
        val (textLines, furigana) = splitFurigana(areaLines)
        val margin = textLines.maxOf { it.thickness } / 2
        TextBlock(
            lines = inReadingOrder(textLines),
            furigana = furigana,
            areaInBubble = bubble?.box
                ?.takeIf { area != bubble }
                ?.let { it.expand(-it.thickness / 20) }
                ?.intersect(area.box.expand(margin))
                ?.intersect(page)
                ?.takeIf { it.area > 0 },
            bounds = (bubble?.box ?: area.box.expand(margin)).intersect(page),
        )
    }
}

/** Furigana are the small characters next to kanji that spell out how it's read. */
private fun splitFurigana(lines: List<Box>): Pair<List<Box>, List<Box>> {
    val largest = lines.maxOf { it.thickness }
    return lines.partition { it.thickness > largest * 0.55 }
}

private fun inReadingOrder(lines: List<Box>): List<Box> {
    val isVertical = lines.sumOf { it.height } > lines.sumOf { it.width }
    return if (isVertical) {
        lines.sortedByDescending { it.centerX }
            .splitWhen { first, next -> next.centerX !in first.left..first.right }
            .flatMap { column -> column.sortedBy { it.top } }
    } else {
        lines.sortedBy { it.centerY }
            .splitWhen { first, next -> next.centerY !in first.top..first.bottom }
            .flatMap { row -> row.sortedBy { it.left } }
    }
}

/** The order blocks on [page] are read in: row by row, where Japanese pages start on the right. */
internal fun inPageOrder(blocks: List<TextBlock>, page: Box, isRightToLeft: Boolean): List<TextBlock> {
    // Two pages next to each other are read one after the other. Other wide images are often slices of a strip.
    val isDoublePage = isRightToLeft && page.width > page.height
    val (rightPage, leftPage) = blocks.partition { !isDoublePage || it.bounds.centerX > page.centerX }
    return listOf(rightPage, leftPage).flatMap { it.inRows(isRightToLeft) }
}

private fun List<TextBlock>.inRows(isRightToLeft: Boolean): List<TextBlock> {
    return sortedBy { it.bounds.centerY }
        .splitWhen { first, next -> next.bounds.centerY !in first.bounds.top..first.bounds.bottom }
        .flatMap { row -> row.sortedBy { if (isRightToLeft) -it.bounds.centerX else it.bounds.centerX } }
}

/** Splits before each item that [startsNew] next to the first one of the current group. */
private fun <T> List<T>.splitWhen(startsNew: (first: T, next: T) -> Boolean): List<List<T>> {
    val groups = mutableListOf<MutableList<T>>()
    forEach { item ->
        val current = groups.lastOrNull()
        if (current == null || startsNew(current.first(), item)) groups += mutableListOf(item) else current += item
    }
    return groups
}
