package mihon.core.translation

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Finds the speech bubbles of a page and the lines of text in them.
 */
internal class TextDetector(
    private val environment: OrtEnvironment,
    options: OrtSession.SessionOptions,
    directory: File,
) : AutoCloseable {

    private val bubbleDetector = environment.createSession(File(directory, BUBBLE_DETECTOR).path, options)
    private val lineDetector = environment.createSession(File(directory, LINE_DETECTOR).path, options)

    fun detect(page: Bitmap): List<TextBlock> {
        val lines = mutableListOf<Box>()
        val areas = mutableListOf<DetectedArea>()
        pageTiles(page.width, page.height).forEach { tile ->
            val image = page.crop(tile)
            val tileAreas = detectAreas(image)
            if (tileAreas.isEmpty()) return@forEach
            areas += tileAreas.map { DetectedArea(it.box.offset(tile), it.kind, it.score) }
            lines += detectLines(image, tileAreas).map { it.offset(tile) }
        }
        return groupLines(
            lines = mergeOverlappingLines(lines),
            areas = mergeOverlappingAreas(areas),
            page = Box(0, 0, page.width, page.height),
        )
    }

    private fun detectAreas(image: Bitmap): List<DetectedArea> {
        val scale = min(AREA_INPUT_SIZE.toFloat() / image.width, AREA_INPUT_SIZE.toFloat() / image.height)
        val scaled = image.scaleSmoothly(
            targetWidth = max((image.width * scale).toInt(), 1),
            targetHeight = max((image.height * scale).toInt(), 1),
        )
        val input = FloatArray(3 * AREA_INPUT_SIZE * AREA_INPUT_SIZE)
        input.fill(AREA_PADDING_COLOR)
        scaled.writeColors(input, AREA_INPUT_SIZE, AREA_INPUT_SIZE) { value, _ -> value.toFloat() }

        return bubbleDetector.runOnImage(environment, input, AREA_INPUT_SIZE, AREA_INPUT_SIZE) { output, shape ->
            val rowSize = shape[2].toInt()
            (0..<shape[1].toInt()).mapNotNull { row ->
                val start = row * rowSize
                val kind = DetectedArea.Kind.entries.maxBy { output[start + 5 + it.ordinal] }
                val score = output[start + 4] * output[start + 5 + kind.ordinal]
                if (score < MIN_AREA_SCORE) return@mapNotNull null

                val centerX = output[start]
                val centerY = output[start + 1]
                val halfWidth = output[start + 2] / 2
                val halfHeight = output[start + 3] / 2
                val box = Box(
                    left = ((centerX - halfWidth) / scale).roundToInt(),
                    top = ((centerY - halfHeight) / scale).roundToInt(),
                    right = ((centerX + halfWidth) / scale).roundToInt(),
                    bottom = ((centerY + halfHeight) / scale).roundToInt(),
                )
                DetectedArea(box.intersect(Box(0, 0, image.width, image.height)), kind, score)
            }
        }
            .let(::mergeOverlappingAreas)
    }

    /** Only looks around [areas], as most of a page is drawings. */
    private fun detectLines(image: Bitmap, areas: List<DetectedArea>): List<Box> {
        val scale = LINE_INPUT_SIZE.toFloat() / max(image.width, image.height)
        val scaled = image.scaleSmoothly(
            targetWidth = max((image.width * scale).roundToInt(), 1),
            targetHeight = max((image.height * scale).roundToInt(), 1),
        )
        val regions = areas.map { it.box.scale(scale).expand(REGION_MARGIN) }
        val collage = arrangeRegions(regions, Box(0, 0, scaled.width, scaled.height))

        val input = FloatArray(3 * collage.width * collage.height)
        scaled.arrange(collage).writeColors(input) { value, color ->
            (value / 255f - COLOR_MEANS[color]) / COLOR_DEVIATIONS[color]
        }
        val textProbabilities = lineDetector
            .runOnImage(environment, input, collage.width, collage.height) { output, _ ->
                FloatArray(output.remaining()).also { output.get(it) }
            }
        return findTextLines(textProbabilities, collage.width, collage.height)
            .mapNotNull { collage.toPage(it)?.scale(1 / scale) }
    }

    private fun Bitmap.arrange(collage: Collage): Bitmap {
        val arranged = createBitmap(collage.width, collage.height)
        arranged.eraseColor(Color.WHITE)
        val canvas = Canvas(arranged)
        collage.pieces.forEach { canvas.drawBitmap(this, it.source.toRect(), it.target.toRect(), null) }
        return arranged
    }

    private fun Box.toRect() = Rect(left, top, right, bottom)

    private fun Box.scale(factor: Float) = Box(
        left = (left * factor).roundToInt(),
        top = (top * factor).roundToInt(),
        right = (right * factor).roundToInt(),
        bottom = (bottom * factor).roundToInt(),
    )

    private fun Box.offset(tile: Box) = Box(left + tile.left, top + tile.top, right + tile.left, bottom + tile.top)

    override fun close() {
        bubbleDetector.close()
        lineDetector.close()
    }

    private companion object {
        const val AREA_INPUT_SIZE = 448
        const val AREA_PADDING_COLOR = 114f
        const val MIN_AREA_SCORE = 0.4f

        const val LINE_INPUT_SIZE = 960

        /** Lines can reach out of the area they're in, and are easier to tell from drawings with what's around them. */
        const val REGION_MARGIN = 38
        val COLOR_MEANS = floatArrayOf(0.485f, 0.456f, 0.406f)
        val COLOR_DEVIATIONS = floatArrayOf(0.229f, 0.224f, 0.225f)
    }
}

/**
 * The boxes around the connected parts of [probabilities], how likely each pixel is to be the middle of a line of text.
 */
internal fun findTextLines(probabilities: FloatArray, width: Int, height: Int): List<Box> {
    val isVisited = BooleanArray(probabilities.size) { probabilities[it] <= MIN_PIXEL_PROBABILITY }
    val pending = IntArray(probabilities.size)
    val lines = mutableListOf<Box>()

    for (start in probabilities.indices) {
        if (isVisited[start]) continue
        isVisited[start] = true
        pending[0] = start
        var pendingCount = 1
        var pixelCount = 0
        var probabilitySum = 0f
        var left = width
        var top = height
        var right = 0
        var bottom = 0

        while (pendingCount > 0) {
            val pixel = pending[--pendingCount]
            val x = pixel % width
            val y = pixel / width
            pixelCount++
            probabilitySum += probabilities[pixel]
            left = min(left, x)
            top = min(top, y)
            right = max(right, x + 1)
            bottom = max(bottom, y + 1)

            for (nextY in max(y - 1, 0)..min(y + 1, height - 1)) {
                for (nextX in max(x - 1, 0)..min(x + 1, width - 1)) {
                    val next = nextY * width + nextX
                    if (!isVisited[next]) {
                        isVisited[next] = true
                        pending[pendingCount++] = next
                    }
                }
            }
        }

        val core = Box(left, top, right, bottom)
        if (core.thickness < 2 || probabilitySum / pixelCount < MIN_LINE_PROBABILITY) continue
        // The model marks lines smaller than they are, so that ones close together stay apart
        val shrinkage = (pixelCount * SHRINKAGE_RATIO / (2 * (core.width + core.height))).roundToInt()
        lines += core.expand(shrinkage).intersect(Box(0, 0, width, height))
    }
    return lines
}

private const val MIN_PIXEL_PROBABILITY = 0.15f
private const val MIN_LINE_PROBABILITY = 0.25f
private const val SHRINKAGE_RATIO = 1.4f
