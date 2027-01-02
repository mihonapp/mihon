package eu.kanade.tachiyomi.ui.reader.viewer.bubble

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import androidx.core.graphics.scale
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.roundToInt
import kotlin.time.measureTimedValue

/** Finds speech bubbles on a page with a model bundled with the app. */
@Inject
@SingleIn(AppScope::class)
class SpeechBubbleDetector(
    private val context: Context,
) {
    // The reader loads pages ahead in parallel, and one run already uses several cores
    private val mutex = Mutex()

    private val environment by lazy { OrtEnvironment.getEnvironment() }

    private val session by lazy {
        val model = context.assets.open(MODEL_FILE).use { it.readBytes() }
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(THREADS)
            // The arena would keep the memory of a run until the app closes
            options.setCPUArenaAllocator(false)
            environment.createSession(model, options)
        }
    }

    /**
     * @param page the page image, at any scale.
     * @return the bubbles with text, in pixels of the page image at [imageWidth] by [imageHeight].
     */
    suspend fun detect(page: Bitmap, imageWidth: Int, imageHeight: Int): List<SpeechBubble> = mutex.withLock {
        val (bubbles, duration) = measureTimedValue {
            OnnxTensor.createTensor(environment, page.toModelInput(), INPUT_SHAPE).use { images ->
                val imageSize = LongBuffer.wrap(longArrayOf(imageWidth.toLong(), imageHeight.toLong()))
                OnnxTensor.createTensor(environment, imageSize, IMAGE_SIZE_SHAPE).use { size ->
                    session.run(mapOf("images" to images, "orig_target_sizes" to size)).use(::readBubbles)
                }
            }
        }
        logcat(LogPriority.DEBUG) { "Found ${bubbles.size} speech bubbles in $duration" }

        val image = Rect(0, 0, imageWidth, imageHeight)
        bubbles.filter { it.bounds.intersect(image) && it.textBounds.intersect(image) }
    }

    /** The image stretched to the model's size, one colour plane after the other, from 0 to 1. */
    private fun Bitmap.toModelInput(): FloatBuffer {
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        scale(INPUT_SIZE, INPUT_SIZE).getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

        val planes = FloatArray(3 * pixels.size)
        pixels.forEachIndexed { index, pixel ->
            planes[index] = (pixel shr 16 and 0xFF) / 255f
            planes[index + pixels.size] = (pixel shr 8 and 0xFF) / 255f
            planes[index + 2 * pixels.size] = (pixel and 0xFF) / 255f
        }
        return FloatBuffer.wrap(planes)
    }

    @Suppress("UNCHECKED_CAST")
    private fun readBubbles(result: OrtSession.Result): List<SpeechBubble> {
        val labels = (result["labels"].get().value as Array<LongArray>).first()
        val boxes = (result["boxes"].get().value as Array<Array<FloatArray>>).first()
        val scores = (result["scores"].get().value as Array<FloatArray>).first()

        fun areas(label: Long) = labels.indices
            .filter { labels[it] == label && scores[it] >= MIN_SCORE }
            .map { index ->
                val (left, top, right, bottom) = boxes[index]
                Rect(left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt())
            }

        val bubbleBounds = areas(BUBBLE_LABEL)
        return areas(BUBBLE_TEXT_LABEL)
            .groupBy { text ->
                bubbleBounds
                    .filter { it.contains(text.centerX(), text.centerY()) }
                    .minByOrNull { it.width() * it.height() }
            }
            .mapNotNull { (bounds, texts) ->
                if (bounds == null) return@mapNotNull null
                val textBounds = Rect(texts.first())
                texts.forEach(textBounds::union)
                SpeechBubble(bounds, textBounds)
            }
    }
}

private const val MODEL_FILE = "comic-text-and-bubble-detector.onnx"
private const val THREADS = 4

private const val INPUT_SIZE = 640
private val INPUT_SHAPE = longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())
private val IMAGE_SIZE_SHAPE = longArrayOf(1, 2)

// The model also finds text outside of bubbles (2)
private const val BUBBLE_LABEL = 0L
private const val BUBBLE_TEXT_LABEL = 1L
private const val MIN_SCORE = 0.4f
