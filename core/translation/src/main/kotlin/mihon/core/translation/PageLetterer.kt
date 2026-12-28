package mihon.core.translation

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.blue
import androidx.core.graphics.green
import androidx.core.graphics.red
import androidx.core.graphics.withTranslation
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** A translation and the lines it takes the place of. */
internal class Lettering(val block: TextBlock, val text: String)

/**
 * Replaces the text on [page], which has to be mutable, with translations one by one.
 */
internal class PageLetterer(private val page: Bitmap) {

    private val canvas = Canvas(page)
    private val pageBox = Box(0, 0, page.width, page.height)

    // A double page is as wide as two
    private val singlePageWidth = min(page.width, page.height)
    private val maxTextSize = singlePageWidth * MAX_TEXT_SIZE
    private val minTextSize = singlePageWidth * MIN_TEXT_SIZE

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        strokeJoin = Paint.Join.ROUND
    }

    /** Returns the area of the page that changed. */
    fun draw(lettering: Lettering): Box {
        val block = lettering.block
        val margin = max(block.lines.maxOf { it.thickness } / 12, 1)
        val textBoxes = (block.lines + block.furigana).map { it.expand(margin).intersect(pageBox) }
        val background = erase(textBoxes, block.areaInBubble)
        val room = growOverBackground(block.lines.reduce(Box::union).shrinkToCore(), block.bounds, background)
        val letteredArea = drawText(lettering.text, room, background)
        return (textBoxes + listOfNotNull(block.areaInBubble) + letteredArea).reduce(Box::union).intersect(pageBox)
    }

    /** Returns the color behind the text in [boxes], which is painted over it. */
    private fun erase(boxes: List<Box>, areaInBubble: Box?): Int {
        val background = medianColor(boxes.flatMap(::edgePixels))
        val paint = Paint().apply { color = background }
        boxes.forEach {
            canvas.drawRect(it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat(), paint)
        }
        areaInBubble?.let { eraseMarks(it, background) }
        return background
    }

    /**
     * Paints over everything in [area] that isn't connected to something outside it, unlike the bubble's outline. That's
     * the furigana and punctuation that are too small to be found as lines.
     */
    private fun eraseMarks(area: Box, background: Int) {
        val pixels = page.crop(area).pixels()
        val isMark = findEnclosed(BooleanArray(pixels.size) { !pixels[it].isCloseTo(background) }, area.width)
        for (y in 0..<area.height) {
            for (x in 0..<area.width) {
                // Along with their blurred edges
                val isNearMark = (max(y - 1, 0)..min(y + 1, area.height - 1)).any { nearY ->
                    (max(x - 1, 0)..min(x + 1, area.width - 1)).any { nearX -> isMark[nearY * area.width + nearX] }
                }
                if (isNearMark) pixels[y * area.width + x] = background
            }
        }
        page.setPixels(pixels, 0, area.width, area.left, area.top, area.width, area.height)
    }

    private fun edgePixels(box: Box): List<Int> {
        return listOf(
            box.copy(bottom = box.top + 1),
            box.copy(top = box.bottom - 1),
            box.copy(right = box.left + 1),
            box.copy(left = box.right - 1),
        )
            .flatMap { page.crop(it).pixels().asList() }
    }

    /** The middle of the text, which leaves the shape of the room for the translation to what's around it. */
    private fun Box.shrinkToCore() = expand(-width * 3 / 10, -height * 3 / 10)

    /**
     * Grows [core] within [bounds] for as long as there's only [background] in the way, so up to a bubble's outline.
     */
    private fun growOverBackground(core: Box, bounds: Box, background: Int): Box {
        val step = max(singlePageWidth / 400, 1)
        var box = core
        do {
            val previous = box
            // Wider first, since English is written in rows whereas the bubble may be made for columns
            repeat(2) {
                box = box.growBy(box.copy(left = box.left - step, right = box.left), bounds, background)
                box = box.growBy(box.copy(left = box.right, right = box.right + step), bounds, background)
            }
            box = box.growBy(box.copy(top = box.top - step, bottom = box.top), bounds, background)
            box = box.growBy(box.copy(top = box.bottom, bottom = box.bottom + step), bounds, background)
        } while (box != previous)
        return box.expand(-step * 2, -step)
    }

    /** Includes [added], next to this box, if it's all background. */
    private fun Box.growBy(added: Box, bounds: Box, background: Int): Box {
        if (added.area == 0L || added.intersect(bounds) != added) return this
        val pixels = page.crop(added).pixels()
        val otherCount = pixels.count { !it.isCloseTo(background) }
        return if (otherCount * 100 <= pixels.size) union(added) else this
    }

    private fun Int.isCloseTo(other: Int): Boolean {
        return max(abs(red - other.red), max(abs(green - other.green), abs(blue - other.blue))) <
            MAX_BACKGROUND_DIFFERENCE
    }

    /** Returns the area the text is in. */
    private fun drawText(text: String, room: Box, background: Int): Box {
        val (layout, area) = fitText(text, room)
        canvas.withTranslation(area.left.toFloat(), area.top + (area.height - layout.height) / 2f) {
            val isDark = ColorUtils.calculateLuminance(background) < 0.4
            // An outline keeps it readable where it reaches over the art
            textPaint.style = Paint.Style.STROKE
            textPaint.strokeWidth = textPaint.textSize / 5
            textPaint.color = background
            layout.draw(this)
            textPaint.style = Paint.Style.FILL
            textPaint.color = if (isDark) Color.WHITE else Color.BLACK
            layout.draw(this)
        }
        // The smallest text can be taller than its area
        val overflow = max(layout.height - area.height, 0) / 2
        return area.expand(0, overflow).expand(ceil(textPaint.textSize / 5).toInt())
    }

    /**
     * Lays [text] out as large as it fits in [room], which is made larger if even the smallest text doesn't.
     */
    private fun fitText(text: String, room: Box): Pair<StaticLayout, Box> {
        var area = room
        while (true) {
            var textSize = maxTextSize
            while (textSize >= minTextSize) {
                textPaint.textSize = textSize
                val longestWord = text.split(' ').maxOf { textPaint.measureText(it) }
                if (longestWord <= area.width) {
                    val layout = layOut(text, area.width)
                    if (layout.height <= area.height) return layout to area
                }
                textSize *= 0.94f
            }
            val growth = ceil(minTextSize / 2).toInt()
            val larger = area.expand(growth, growth / 2).intersect(pageBox)
            if (larger == area) return layOut(text, area.width) to area
            area = larger
        }
    }

    private fun layOut(text: String, width: Int): StaticLayout {
        return StaticLayout.Builder.obtain(text, 0, text.length, textPaint, max(width, 1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED)
            .build()
    }

    private companion object {
        // In widths of a page
        const val MAX_TEXT_SIZE = 0.03f
        const val MIN_TEXT_SIZE = 0.017f

        const val MAX_BACKGROUND_DIFFERENCE = 56
    }
}

/**
 * Leaves the parts of [mask], an area [width] wide, that don't touch its edges.
 */
internal fun findEnclosed(mask: BooleanArray, width: Int): BooleanArray {
    val height = mask.size / width
    val enclosed = mask.copyOf()
    val pending = ArrayDeque<Int>()
    fun exclude(x: Int, y: Int) {
        val index = y * width + x
        if (x in 0..<width && y in 0..<height && enclosed[index]) {
            enclosed[index] = false
            pending += index
        }
    }
    for (x in 0..<width) {
        exclude(x, 0)
        exclude(x, height - 1)
    }
    for (y in 0..<height) {
        exclude(0, y)
        exclude(width - 1, y)
    }
    while (pending.isNotEmpty()) {
        val index = pending.removeLast()
        for (y in index / width - 1..index / width + 1) {
            for (x in index % width - 1..index % width + 1) exclude(x, y)
        }
    }
    return enclosed
}

/** The color that's in the middle of [pixels] in each of its channels. */
internal fun medianColor(pixels: List<Int>): Int {
    fun median(channel: (Int) -> Int) = pixels.map(channel).sorted()[pixels.size / 2]
    return Color.rgb(median { it.red }, median { it.green }, median { it.blue })
}
