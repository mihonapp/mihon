package eu.kanade.tachiyomi.data.translate.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONArray
import tachiyomi.core.common.util.system.logcat
import java.nio.FloatBuffer
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class PpLine(val text: String, val box: IntArray, val confidence: Float)

/**
 * PP-OCRv6 (detection + recognition via LiteRT) with a Korean PP-OCRv5 ONNX
 * recognition fallback for low-confidence lines. All inference runs on one
 * dedicated worker thread, which LiteRT model lifetimes require.
 *
 * Pre/post-processing follows the official PP-OCRv6 LiteRT integration recipe
 * (letterboxed 640x640 detection, DB thresholds 0.2/0.45, unclip 1.4, BGR
 * normalization, CTC greedy decode). Resizing uses plain bilinear sampling
 * instead of the reference two-pass fixed-point version.
 */
object PpOcrEngine {

    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ppocr-worker")
    }.asCoroutineDispatcher()

    suspend fun recognize(context: Context, bitmap: Bitmap): List<PpLine> =
        withContext(worker) { recognizeBlocking(context, bitmap) }

    // ---------------------------------------------------------------------------------------------
    // Worker-thread state. Everything below (except recognize) runs on the worker only.

    private var environment: Environment? = null
    private val graphs = mutableMapOf<PpOcrModels.Spec, Graph>()
    private var vocabularyV6: List<String>? = null
    private var vocabularyKo: List<String>? = null
    private var ortEnvironment: OrtEnvironment? = null
    private var koreanSession: OrtSession? = null

    private fun recognizeBlocking(context: Context, bitmap: Bitmap): List<PpLine> {
        val started = System.nanoTime()
        PpOcrModels.ensureDownloaded(context)

        val detStart = System.nanoTime()
        val (detInput, transform) = letterbox(bitmap)
        val prob = graph(context, PpOcrModels.DET).run(detInput)
        val boxes = dbPostprocess(prob, transform)
        val detMs = (System.nanoTime() - detStart) / 1_000_000

        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)

        val recStart = System.nanoTime()
        val lines = mutableListOf<PpLine>()
        for (box in boxes.take(MAX_BOXES)) {
            val crop = warpCrop(pixels, bitmap.width, bitmap.height, box)
            val (rgb, width, height) =
                if (crop.height * 2 >= crop.width * 3) rotateCcw90(crop) else crop
            var result = recognizeV6(context, rgb, width, height)
            if (result.second < KOREAN_CONFIDENCE_TRIGGER) {
                val korean = recognizeKorean(context, rgb, width, height)
                if (korean.second > result.second) result = korean
            }
            val (text, confidence) = result
            if (text.isBlank() || confidence < MIN_CONFIDENCE) continue
            val (left, top, right, bottom) = bbox(box)
            lines.add(PpLine(text, intArrayOf(left, top, right - left, bottom - top), confidence))
        }
        val recMs = (System.nanoTime() - recStart) / 1_000_000
        logcat {
            "PpOcr det=${detMs}ms rec=${recMs}ms total=${(System.nanoTime() - started) / 1_000_000}ms lines=${lines.size}"
        }
        return lines
    }

    // ---------------------------------------------------------------------------------------------
    // Detection

    private data class Letterbox(val scale: Float, val padX: Float, val padY: Float)

    private fun letterbox(bitmap: Bitmap): Pair<FloatArray, Letterbox> {
        val size = DET_SIZE
        val scale = min(size.toFloat() / bitmap.width, size.toFloat() / bitmap.height)
        val resizedW = max(1, (bitmap.width * scale).roundToInt())
        val resizedH = max(1, (bitmap.height * scale).roundToInt())
        val padX = (size - resizedW) / 2f
        val padY = (size - resizedH) / 2f

        val scaled = Bitmap.createScaledBitmap(bitmap, resizedW, resizedH, true)
        val canvasBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(canvasBitmap)
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(scaled, padX, padY, null)

        val pixels = IntArray(size * size)
        canvasBitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        return detNormalize(pixels) to Letterbox(scale, padX, padY)
    }

    private fun detNormalize(argb: IntArray): FloatArray {
        val plane = argb.size
        val out = FloatArray(plane * 3)
        for (channel in 0 until 3) {
            val offset = (2 - channel) * plane
            val mean = DET_MEAN[channel] * 255f
            val std = DET_STD[channel] * 255f
            for (i in argb.indices) {
                val value = when (channel) {
                    0 -> Color.red(argb[i])
                    1 -> Color.green(argb[i])
                    else -> Color.blue(argb[i])
                }
                out[offset + i] = (value - mean) / std
            }
        }
        return out
    }

    /** One detected text region: 8 floats (TL, TR, BR, BL) in original image coordinates. */
    private data class DetBox(val corners: FloatArray)

    private fun dbPostprocess(prob: FloatArray, transform: Letterbox): List<DetBox> {
        val size = DET_SIZE
        val visited = BooleanArray(prob.size)
        val stack = IntArray(prob.size)
        val boxes = mutableListOf<DetBox>()

        for (start in prob.indices) {
            if (visited[start]) continue
            if (prob[start] <= BITMAP_THRESHOLD) {
                visited[start] = true
                continue
            }
            var head = 0
            var tail = 0
            stack[tail++] = start
            visited[start] = true
            val component = mutableListOf<Int>()
            var scoreSum = 0f

            fun tryPush(next: Int) {
                if (!visited[next] && prob[next] > BITMAP_THRESHOLD) {
                    visited[next] = true
                    stack[tail++] = next
                }
            }

            while (head < tail) {
                val index = stack[head++]
                component.add(index)
                scoreSum += prob[index]
                val x = index % size
                val y = index / size
                if (x > 0) tryPush(index - 1)
                if (x < size - 1) tryPush(index + 1)
                if (y > 0) tryPush(index - size)
                if (y < size - 1) tryPush(index + size)
            }
            val score = scoreSum / component.size
            if (score < BOX_THRESHOLD) continue

            val rect = minAreaRect(component, size) ?: continue
            val (shortSide, corners) = unclip(rect, UNCLIP_RATIO)
            if (shortSide < MIN_SHORT_SIDE) continue

            val mapped = FloatArray(8)
            for (i in 0 until 4) {
                mapped[i * 2] = (corners[i * 2] - transform.padX) / transform.scale
                mapped[i * 2 + 1] = (corners[i * 2 + 1] - transform.padY) / transform.scale
            }
            boxes.add(DetBox(mapped))
        }

        return boxes.sortedWith(
            compareBy<DetBox> { box -> (0..3).minOf { box.corners[it * 2 + 1] } }
                .thenBy { box -> (0..3).minOf { box.corners[it * 2] } },
        )
    }

    private fun minAreaRect(component: List<Int>, size: Int): MinRect? {
        val points = component.map { index -> (index % size).toFloat() to (index / size).toFloat() }
        val hull = convexHull(points)
        if (hull.size < 3) return null

        var bestArea = Float.MAX_VALUE
        var best: MinRect? = null
        for (i in hull.indices) {
            val (x1, y1) = hull[i]
            val (x2, y2) = hull[(i + 1) % hull.size]
            val dx = x2 - x1
            val dy = y2 - y1
            val length = sqrt(dx * dx + dy * dy)
            if (length == 0f) continue
            val ux = dx / length
            val uy = dy / length
            val vx = -uy
            val vy = ux
            var minU = Float.MAX_VALUE
            var maxU = -Float.MAX_VALUE
            var minV = Float.MAX_VALUE
            var maxV = -Float.MAX_VALUE
            for ((x, y) in hull) {
                val u = x * ux + y * uy
                val v = x * vx + y * vy
                if (u < minU) minU = u
                if (u > maxU) maxU = u
                if (v < minV) minV = v
                if (v > maxV) maxV = v
            }
            val area = (maxU - minU) * (maxV - minV)
            if (area < bestArea) {
                bestArea = area
                best = MinRect(ux, uy, vx, vy, minU, maxU, minV, maxV)
            }
        }
        return best
    }

    private data class MinRect(
        val ux: Float,
        val uy: Float,
        val vx: Float,
        val vy: Float,
        val minU: Float,
        val maxU: Float,
        val minV: Float,
        val maxV: Float,
    )

    /** Returns the short side (pre-unclip) and the unclipped corners packed TL,TR,BR,BL. */
    private fun unclip(rect: MinRect, ratio: Float): Pair<Float, FloatArray> {
        val width = rect.maxU - rect.minU
        val height = rect.maxV - rect.minV
        val area = width * height
        val perimeter = 2f * (width + height)
        val offset = if (perimeter > 0f) area * ratio / perimeter else 0f
        val centerU = (rect.minU + rect.maxU) / 2f
        val centerV = (rect.minV + rect.maxV) / 2f
        val halfW = width / 2f + offset
        val halfH = height / 2f + offset

        fun corner(du: Float, dv: Float): FloatArray {
            val u = centerU + du
            val v = centerV + dv
            return floatArrayOf(u * rect.ux + v * rect.vx, u * rect.uy + v * rect.vy)
        }
        val corners = corner(-halfW, -halfH) + corner(halfW, -halfH) +
            corner(halfW, halfH) + corner(-halfW, halfH)
        return min(width, height) to corners
    }

    private fun convexHull(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        if (points.size <= 1) return points
        val sorted = points.sortedWith(compareBy<Pair<Float, Float>> { it.first }.thenBy { it.second })
        fun cross(o: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>): Float =
            (a.first - o.first) * (b.second - o.second) - (a.second - o.second) * (b.first - o.first)

        val lower = mutableListOf<Pair<Float, Float>>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(p)
        }
        val upper = mutableListOf<Pair<Float, Float>>()
        for (i in sorted.indices.reversed()) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(p)
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        return lower + upper
    }

    // ---------------------------------------------------------------------------------------------
    // Cropping

    private data class RgbCrop(val data: ByteArray, val width: Int, val height: Int)

    private fun warpCrop(pixels: IntArray, imageWidth: Int, imageHeight: Int, box: DetBox): RgbCrop {
        val corners = box.corners
        val topWidth = distance(corners, 0, 2)
        val sideHeight = distance(corners, 2, 4)
        val cropW = topWidth.roundToInt().coerceIn(8, 2048)
        val cropH = sideHeight.roundToInt().coerceIn(8, 2048)
        val dst = floatArrayOf(0f, 0f, cropW.toFloat(), 0f, cropW.toFloat(), cropH.toFloat(), 0f, cropH.toFloat())
        val homography = solveHomography(dst, corners)

        val out = ByteArray(cropW * cropH * 3)
        for (y in 0 until cropH) {
            for (x in 0 until cropW) {
                val denom = homography[6] * x + homography[7] * y + 1f
                val sx = ((homography[0] * x + homography[1] * y + homography[2]) / denom)
                    .coerceIn(0f, (imageWidth - 1).toFloat())
                val sy = ((homography[3] * x + homography[4] * y + homography[5]) / denom)
                    .coerceIn(0f, (imageHeight - 1).toFloat())
                val x0 = floor(sx).toInt()
                val y0 = floor(sy).toInt()
                val x1 = min(x0 + 1, imageWidth - 1)
                val y1 = min(y0 + 1, imageHeight - 1)
                val fx = sx - x0
                val fy = sy - y0
                val i00 = pixels[y0 * imageWidth + x0]
                val i10 = pixels[y0 * imageWidth + x1]
                val i01 = pixels[y1 * imageWidth + x0]
                val i11 = pixels[y1 * imageWidth + x1]
                val offset = (y * cropW + x) * 3
                out[offset] = blend(Color.red(i00), Color.red(i10), Color.red(i01), Color.red(i11), fx, fy)
                out[offset + 1] = blend(Color.green(i00), Color.green(i10), Color.green(i01), Color.green(i11), fx, fy)
                out[offset + 2] = blend(Color.blue(i00), Color.blue(i10), Color.blue(i01), Color.blue(i11), fx, fy)
            }
        }
        return RgbCrop(out, cropW, cropH)
    }

    private fun blend(c00: Int, c10: Int, c01: Int, c11: Int, fx: Float, fy: Float): Byte {
        val top = c00 + (c10 - c00) * fx
        val bottom = c01 + (c11 - c01) * fx
        return (top + (bottom - top) * fy).roundToInt().coerceIn(0, 255).toByte()
    }

    private fun distance(corners: FloatArray, a: Int, b: Int): Float {
        val dx = corners[b] - corners[a]
        val dy = corners[b + 1] - corners[a + 1]
        return sqrt(dx * dx + dy * dy)
    }

    private fun bbox(box: DetBox): IntArray {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (i in 0 until 4) {
            left = min(left, box.corners[i * 2].roundToInt())
            top = min(top, box.corners[i * 2 + 1].roundToInt())
            right = max(right, box.corners[i * 2].roundToInt())
            bottom = max(bottom, box.corners[i * 2 + 1].roundToInt())
        }
        return intArrayOf(max(0, left), max(0, top), right, bottom)
    }

    private fun rotateCcw90(crop: RgbCrop): RgbCrop {
        val (w, h) = crop.width to crop.height
        val out = ByteArray(crop.data.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val dstX = y
                val dstY = w - 1 - x
                val srcOffset = (y * w + x) * 3
                val dstOffset = (dstY * h + dstX) * 3
                out[dstOffset] = crop.data[srcOffset]
                out[dstOffset + 1] = crop.data[srcOffset + 1]
                out[dstOffset + 2] = crop.data[srcOffset + 2]
            }
        }
        return RgbCrop(out, h, w)
    }

    /** Solves the dst->src homography (8 unknowns, h33 = 1) by Gaussian elimination. */
    private fun solveHomography(dst: FloatArray, src: FloatArray): FloatArray {
        val rows = Array(8) { FloatArray(9) }
        for (i in 0 until 4) {
            val x = dst[i * 2]
            val y = dst[i * 2 + 1]
            val bigX = src[i * 2]
            val bigY = src[i * 2 + 1]
            rows[i * 2] = floatArrayOf(x, y, 1f, 0f, 0f, 0f, -bigX * x, -bigX * y, bigX)
            rows[i * 2 + 1] = floatArrayOf(0f, 0f, 0f, x, y, 1f, -bigY * x, -bigY * y, bigY)
        }
        for (col in 0 until 8) {
            var pivot = col
            for (row in col + 1 until 8) {
                if (kotlin.math.abs(rows[row][col]) > kotlin.math.abs(rows[pivot][col])) pivot = row
            }
            if (pivot != col) {
                val tmp = rows[col]
                rows[col] = rows[pivot]
                rows[pivot] = tmp
            }
            val divisor = rows[col][col]
            for (row in col + 1 until 8) {
                val factor = rows[row][col] / divisor
                if (factor == 0f) continue
                for (k in col until 9) rows[row][k] -= factor * rows[col][k]
            }
        }
        val solution = FloatArray(8)
        for (row in 7 downTo 0) {
            var sum = rows[row][8]
            for (k in row + 1 until 8) sum -= rows[row][k] * solution[k]
            solution[row] = sum / rows[row][row]
        }
        return solution
    }

    // ---------------------------------------------------------------------------------------------
    // Recognition

    private fun recognizeV6(context: Context, rgb: ByteArray, width: Int, height: Int): Pair<String, Float> {
        var cropRgb = rgb
        var cropW = width
        var cropH = height
        var naturalW = ceil(REC_HEIGHT * cropW.toDouble() / cropH).toInt()
        if (naturalW > REC_BUCKETS.last()) {
            val scaledW = (cropW * REC_BUCKETS.last().toDouble() / naturalW).toInt().coerceAtLeast(1)
            cropRgb = resizeRgb(cropRgb, cropW, cropH, scaledW, cropH)
            cropW = scaledW
            naturalW = ceil(REC_HEIGHT * cropW.toDouble() / cropH).toInt()
        }
        val bucket = REC_BUCKETS.first { naturalW <= it }
        val input = recInputV6(cropRgb, cropW, cropH, bucket)
        val probs = graph(context, specForWidth(bucket)).run(input)
        return decodeCtc(probs, vocabulary(context), VOCABULARY_SIZE)
    }

    private fun recognizeKorean(context: Context, rgb: ByteArray, width: Int, height: Int): Pair<String, Float> {
        val resizedW = min(KOREAN_WIDTH, ceil(REC_HEIGHT * width.toDouble() / height).toInt().coerceAtLeast(1))
        val resized = resizeRgb(rgb, width, height, resizedW, REC_HEIGHT)
        val plane = REC_HEIGHT * KOREAN_WIDTH
        val input = FloatArray(plane * 3) { -1f }
        for (channel in 0 until 3) {
            val offset = (2 - channel) * plane
            for (y in 0 until REC_HEIGHT) {
                for (x in 0 until resizedW) {
                    val value = resized[(y * resizedW + x) * 3 + channel].toInt() and 0xFF
                    input[offset + y * KOREAN_WIDTH + x] = (value - 127.5f) / 127.5f
                }
            }
        }
        val probs = runKorean(context, input)
        return decodeCtc(probs, koreanVocabulary(context), KOREAN_VOCABULARY_SIZE)
    }

    private fun recInputV6(rgb: ByteArray, width: Int, height: Int, targetWidth: Int): FloatArray {
        val resizedW = ceil(REC_HEIGHT * width.toDouble() / height).toInt().coerceAtMost(targetWidth)
        val resized = resizeRgb(rgb, width, height, resizedW, REC_HEIGHT)
        val plane = REC_HEIGHT * targetWidth
        val out = FloatArray(plane * 3)
        for (channel in 0 until 3) {
            val offset = (2 - channel) * plane
            for (y in 0 until REC_HEIGHT) {
                for (x in 0 until resizedW) {
                    val value = resized[(y * resizedW + x) * 3 + channel].toInt() and 0xFF
                    out[offset + y * targetWidth + x] = (value - 127.5f) / 127.5f
                }
            }
        }
        return out
    }

    private fun resizeRgb(src: ByteArray, sw: Int, sh: Int, dw: Int, dh: Int): ByteArray {
        if (sw == dw && sh == dh) return src
        val dst = ByteArray(dw * dh * 3)
        for (y in 0 until dh) {
            val srcY = ((y + 0.5f) * sh / dh - 0.5f).coerceIn(0f, (sh - 1).toFloat())
            val y0 = floor(srcY).toInt()
            val y1 = min(y0 + 1, sh - 1)
            val fy = srcY - y0
            for (x in 0 until dw) {
                val srcX = ((x + 0.5f) * sw / dw - 0.5f).coerceIn(0f, (sw - 1).toFloat())
                val x0 = floor(srcX).toInt()
                val x1 = min(x0 + 1, sw - 1)
                val fx = srcX - x0
                val s00 = (y0 * sw + x0) * 3
                val s10 = (y0 * sw + x1) * 3
                val s01 = (y1 * sw + x0) * 3
                val s11 = (y1 * sw + x1) * 3
                val offset = (y * dw + x) * 3
                for (channel in 0 until 3) {
                    dst[offset + channel] = blend(
                        src[s00 + channel].toInt() and 0xFF,
                        src[s10 + channel].toInt() and 0xFF,
                        src[s01 + channel].toInt() and 0xFF,
                        src[s11 + channel].toInt() and 0xFF,
                        fx,
                        fy,
                    )
                }
            }
        }
        return dst
    }

    private fun decodeCtc(probabilities: FloatArray, vocabulary: List<String>, classCount: Int): Pair<String, Float> {
        val timesteps = probabilities.size / classCount
        val text = StringBuilder()
        var previous = -1
        var confidenceSum = 0f
        var emitted = 0
        for (t in 0 until timesteps) {
            val offset = t * classCount
            var best = 0
            var bestValue = probabilities[offset]
            for (c in 1 until classCount) {
                val value = probabilities[offset + c]
                if (value > bestValue) {
                    bestValue = value
                    best = c
                }
            }
            if (best != previous && best != 0) {
                text.append(vocabulary[best])
                confidenceSum += bestValue
                emitted++
            }
            previous = best
        }
        return text.toString() to if (emitted == 0) 0f else confidenceSum / emitted
    }

    private fun vocabulary(context: Context): List<String> {
        vocabularyV6?.let { return it }
        val file = PpOcrModels.file(context, PpOcrModels.CHARACTERS)
        val json = JSONArray(file.readText(Charsets.UTF_8))
        require(json.length() == VOCABULARY_SIZE) { "Unexpected vocabulary size: ${json.length()}" }
        return List(json.length()) { json.getString(it) }.also { vocabularyV6 = it }
    }

    private fun koreanVocabulary(context: Context): List<String> {
        vocabularyKo?.let { return it }
        val lines = PpOcrModels.file(context, PpOcrModels.KOREAN_DICT)
            .readLines(Charsets.UTF_8)
            .filter { it.isNotEmpty() }
        // PaddleOCR CTC reserves index 0 for blank; the dictionary itself starts at 1.
        return (listOf("blank") + lines).also { vocabularyKo = it }
    }

    // ---------------------------------------------------------------------------------------------
    // LiteRT / ONNX plumbing (worker thread only)

    private fun graph(context: Context, spec: PpOcrModels.Spec): Graph =
        graphs.getOrPut(spec) { Graph(spec) }.also { it.ensureCreated(context) }

    private class Graph(private val spec: PpOcrModels.Spec) {
        private var model: CompiledModel? = null
        private var inputs: List<TensorBuffer> = emptyList()
        private var outputs: List<TensorBuffer> = emptyList()
        private var gpuFailed = false

        fun run(values: FloatArray): FloatArray {
            val created = model ?: error("model not created: ${spec.filename}")
            inputs.single().writeFloat(values)
            created.run(inputs, outputs, SIGNATURE)
            return outputs.single().readFloat()
        }

        fun ensureCreated(context: Context) {
            if (model != null) return
            val path = PpOcrModels.file(context, spec).absolutePath
            val env = environment ?: Environment.create().also { environment = it }
            try {
                create(path, env, useGpu = true)
            } catch (e: Exception) {
                if (gpuFailed) throw e
                gpuFailed = true
                logcat { "PpOcr GPU unavailable for ${spec.filename}, falling back to CPU: ${e.message}" }
                create(path, env, useGpu = false)
            }
        }

        private fun create(path: String, env: Environment, useGpu: Boolean) {
            val options = if (useGpu) {
                CompiledModel.Options(setOf(Accelerator.GPU)).apply {
                    gpuOptions = CompiledModel.GpuOptions(precision = CompiledModel.GpuOptions.Precision.FP32)
                }
            } else {
                CompiledModel.Options(setOf(Accelerator.CPU))
            }
            val created = CompiledModel.create(path, options, env)
            model = created
            inputs = created.createInputBuffers(SIGNATURE)
            outputs = created.createOutputBuffers(SIGNATURE)
            require(inputs.size == 1 && outputs.size == 1) { "Unexpected buffer count for ${spec.filename}" }
        }
    }

    private fun runKorean(context: Context, input: FloatArray): FloatArray {
        val env = ortEnvironment ?: OrtEnvironment.getEnvironment().also { ortEnvironment = it }
        val session = koreanSession ?: env.createSession(
            PpOcrModels.file(context, PpOcrModels.KOREAN_ONNX).absolutePath,
            OrtSession.SessionOptions(),
        ).also { koreanSession = it }
        val buffer = FloatBuffer.wrap(input)
        OnnxTensor.createTensor(
            env,
            buffer,
            longArrayOf(1, 3, REC_HEIGHT.toLong(), KOREAN_WIDTH.toLong()),
        ).use { tensor ->
            session.run(mapOf("x" to tensor)).use { result ->
                val output = result[0] as OnnxTensor
                val floatBuffer = output.floatBuffer
                val values = FloatArray(floatBuffer.remaining())
                floatBuffer.get(values)
                return values
            }
        }
    }

    private fun specForWidth(targetWidth: Int): PpOcrModels.Spec = when (targetWidth) {
        320 -> PpOcrModels.REC_320
        640 -> PpOcrModels.REC_640
        else -> PpOcrModels.REC_960
    }

    const val SIGNATURE = "serving_default"
    const val DET_SIZE = 640
    const val REC_HEIGHT = 48
    const val KOREAN_WIDTH = 320
    const val VOCABULARY_SIZE = 18710
    const val KOREAN_VOCABULARY_SIZE = 11946
    const val BITMAP_THRESHOLD = 0.2f
    const val BOX_THRESHOLD = 0.45f
    const val UNCLIP_RATIO = 1.4f
    const val MIN_SHORT_SIDE = 3f
    const val MAX_BOXES = 300
    const val MIN_CONFIDENCE = 0.3f
    const val KOREAN_CONFIDENCE_TRIGGER = 0.6f
    val REC_BUCKETS = listOf(320, 640, 960)
    val DET_MEAN = floatArrayOf(0.406f, 0.456f, 0.485f)
    val DET_STD = floatArrayOf(0.225f, 0.224f, 0.229f)
}
