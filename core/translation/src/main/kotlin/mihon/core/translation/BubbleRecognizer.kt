package mihon.core.translation

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Reads all the Japanese text in a bubble at once, leaving out furigana.
 */
internal class BubbleRecognizer(
    private val environment: OrtEnvironment,
    options: OrtSession.SessionOptions,
    directory: File,
) : AutoCloseable {

    private val session = environment.createSession(File(directory, BUBBLE_RECOGNIZER).path, options)
    private val characters = readBubbleCharacters(File(directory, BUBBLE_CHARACTERS).readText())

    fun recognize(page: Bitmap, area: Box): RecognizedText {
        val size = bubbleInputSize(area.width, area.height)
        val input = FloatArray(3 * size.width * size.height)
        pad(page.crop(area).scaleSmoothly(size.contentWidth, size.contentHeight), size.width, size.height)
            .writeColors(input, isRedFirst = true) { value, _ -> value.toFloat() }

        val shape = longArrayOf(1, 3, size.height.toLong(), size.width.toLong())
        return OnnxTensor.createTensor(environment, FloatBuffer.wrap(input), shape).use { image ->
            session.run(mapOf(session.inputNames.first() to image)).use { result ->
                val scores = (result["scores"].get() as OnnxTensor).floatBuffer
                val classes = (result["ids"].get() as OnnxTensor).longBuffer
                val readingOrder = (result["order"].get() as OnnxTensor).longBuffer
                val found = List(readingOrder.remaining()) { readingOrder[it].toInt() }
                RecognizedText(
                    // The last class is for what turned out not to be a character
                    text = found.joinToString("") { characters.getOrElse(classes[it].toInt()) { "" } },
                    confidence = if (found.isEmpty()) 0f else found.map { scores[it] }.average().toFloat(),
                )
            }
        }
    }

    /** Fills what's left of the input with the color around the text. */
    private fun pad(content: Bitmap, width: Int, height: Int): Bitmap {
        val pixels = content.pixels()
        val edge = pixels.filterIndexed { index, _ ->
            val x = index % content.width
            val y = index / content.width
            x == 0 || y == 0 || x == content.width - 1 || y == content.height - 1
        }
        return createBitmap(width, height).also {
            it.eraseColor(medianColor(edge))
            Canvas(it).drawBitmap(content, 0f, 0f, null)
        }
    }

    override fun close() = session.close()
}

/** The size of the model's input for a bubble, and of the bubble in its upper left corner. */
internal data class BubbleInputSize(val width: Int, val height: Int, val contentWidth: Int, val contentHeight: Int)

/** The largest size the shape of a [width] by [height] bubble can have in the number of cells the model takes. */
internal fun bubbleInputSize(width: Int, height: Int): BubbleInputSize {
    fun cells(length: Int, scale: Double) = ceil(length * scale).toInt()

    var scale = 0.0
    var tooLargeScale = MAX_CELL_COUNT.toDouble()
    repeat(60) {
        val middle = (scale + tooLargeScale) / 2
        val cellCount = cells(width, middle).toLong() * cells(height, middle)
        if (cellCount <= MAX_CELL_COUNT) scale = middle else tooLargeScale = middle
    }
    val inputWidth = cells(width, scale) * CELL_SIZE
    val inputHeight = cells(height, scale) * CELL_SIZE
    return BubbleInputSize(
        width = inputWidth,
        height = inputHeight,
        contentWidth = (width * scale * CELL_SIZE).roundToInt().coerceIn(1, inputWidth),
        contentHeight = (height * scale * CELL_SIZE).roundToInt().coerceIn(1, inputHeight),
    )
}

/** The characters of the model by class: the ones in its [vocabulary], then combinations of ! and ?. */
internal fun readBubbleCharacters(vocabulary: String): List<String> {
    val single = Json.parseToJsonElement(vocabulary).jsonObject.getValue("characters").jsonArray
        .map { it.jsonPrimitive.content }
    val marks = listOf("!", "?")
    val pairs = marks.flatMap { first -> marks.map { first + it } }
    val triples = pairs.flatMap { pair -> marks.map { pair + it } }
    return single + List(SINGLE_CHARACTER_COUNT - single.size) { "" } + pairs + triples
}

private const val CELL_SIZE = 16
private const val MAX_CELL_COUNT = 256
private const val SINGLE_CHARACTER_COUNT = 6818
