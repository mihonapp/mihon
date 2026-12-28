package mihon.core.translation

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** What a line or bubble says, and how sure the recognizer is of it from 0 to 1. */
internal class RecognizedText(val text: String, val confidence: Float)

/**
 * Reads lines of text made up of [characters]. A line is taken as vertical when it's more than [verticalRatio] times as
 * tall as it's wide.
 */
internal class TextRecognizer(
    private val environment: OrtEnvironment,
    options: OrtSession.SessionOptions,
    model: File,
    private val characters: List<String>,
    private val verticalRatio: Float,
) : AutoCloseable {

    private val session = environment.createSession(model.path, options)

    fun recognize(page: Bitmap, line: Box): RecognizedText {
        val isVertical = line.height > line.width * verticalRatio
        // The model reads vertical text lying on its side
        val image = page.crop(line, rotation = if (isVertical) -90f else 0f)
        val width = max((image.width.toFloat() * INPUT_HEIGHT / image.height).roundToInt(), MIN_INPUT_WIDTH)
        val input = FloatArray(3 * width * INPUT_HEIGHT)
        image.scaleSmoothly(width, INPUT_HEIGHT).writeColors(input) { value, _ -> value / 127.5f - 1f }

        return session.runOnImage(environment, input, width, INPUT_HEIGHT) { output, shape ->
            val scores = FloatArray(output.remaining()).also { output.get(it) }
            readCharacters(scores, classCount = shape[2].toInt(), characters)
        }
    }

    override fun close() = session.close()

    private companion object {
        const val INPUT_HEIGHT = 48
        const val MIN_INPUT_WIDTH = 16
    }
}

/**
 * Turns the [scores] for each of the [classCount] classes at every step along a line into text. The first class is no
 * character, the last one a space, and a character spanning several steps in a row is only written once.
 */
internal fun readCharacters(scores: FloatArray, classCount: Int, characters: List<String>): RecognizedText {
    val text = StringBuilder()
    var confidenceSum = 0f
    var characterCount = 0
    var previousClass = 0
    for (stepStart in scores.indices step classCount) {
        var best = 0
        for (candidate in 1..<classCount) {
            if (scores[stepStart + candidate] > scores[stepStart + best]) best = candidate
        }
        if (best != 0 && best != previousClass) {
            text.append(characters.getOrElse(best - 1) { " " })
            confidenceSum += scores[stepStart + best]
            characterCount++
        }
        previousClass = best
    }
    return RecognizedText(text.toString(), if (characterCount == 0) 0f else confidenceSum / characterCount)
}

/** The characters listed in the [config] of a PaddleOCR model. */
internal fun readCharacterDictionary(config: String): List<String> {
    return config.substringAfter("character_dict:\n")
        .lineSequence()
        .takeWhile { it.startsWith("  - ") }
        .map { it.removePrefix("  - ") }
        .map { if (it.length > 1) it.removeSurrounding("'").replace("''", "'") else it }
        .toList()
}
