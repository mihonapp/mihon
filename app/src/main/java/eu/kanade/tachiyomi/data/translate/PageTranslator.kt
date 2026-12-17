package eu.kanade.tachiyomi.data.translate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.TextRecognizerOptionsInterface
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import eu.kanade.tachiyomi.data.translate.ocr.PpOcrEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One bubble of a translated page: geometry plus source and current translation. */
data class BubbleData(val rect: IntArray, val source: String, val translation: String)

/**
 * Translates a reader page to Arabic: ML Kit recognises the text on-device, the
 * Rust core cleans the bubbles and typesets the translation.
 */
object PageTranslator {

    private const val LIBRARY = "manhwa_translate"
    private const val TARGET_LANGUAGE = "ar"
    private const val TRANSLATOR = "google"

    // Pages are downscaled before translation: OCR stays accurate while the JNI
    // round trip and the decoded bitmap stay inside what low-end devices can allocate.
    private const val MAX_DIMENSION = 4500

    // Tall webtoon strips are OCRed in overlapping tiles of this height.
    private const val TILE_HEIGHT = 2800
    private const val TILE_OVERLAP = 260

    // Devices ship different font notches; the first one present is used.
    private val ARABIC_FONT_CANDIDATES = listOf(
        "/system/fonts/NotoNaskhArabic-Regular.ttf",
        "/system/fonts/NotoSansArabic-Regular.ttf",
        "/system/fonts/NotoNaskhArabic-Regular.otf",
        "/system/fonts/DroidSansArabic.ttf",
    )

    private val DEFAULT_FONT_CANDIDATES = listOf(
        "/system/fonts/NotoSans-Regular.ttf",
        "/system/fonts/Roboto-Regular.ttf",
        "/system/fonts/NotoSans-Regular.otf",
        "/system/fonts/DroidSans.ttf",
    )

    val isAvailable: Boolean = runCatching { System.loadLibrary(LIBRARY) }.isSuccess

    private enum class Script { KOREAN, LATIN, JAPANESE, CHINESE }

    private data class ScriptRecognizer(val script: Script, val client: TextRecognizer)

    // Korean first: manhwa is the common case, and the script-match early exit
    // in recogniseTile then costs a single inference per tile.
    private val recognizers: List<ScriptRecognizer> by lazy {
        listOf(
            ScriptRecognizer(Script.KOREAN, TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())),
            ScriptRecognizer(Script.LATIN, TextRecognition.getClient(TextRecognizerOptions.Builder().build())),
            ScriptRecognizer(
                Script.JAPANESE,
                TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()),
            ),
            ScriptRecognizer(Script.CHINESE, TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())),
        )
    }

    suspend fun translate(
        page: ByteArray,
        appContext: Context,
        targetLang: String = TARGET_LANGUAGE,
        translator: String = TRANSLATOR,
        apiKey: String = "",
        ocrEngine: String = "mlkit",
    ): Pair<Bitmap, List<BubbleData>> = withContext(Dispatchers.Default) {
        check(isAvailable) { "native translation library is missing for this ABI" }
        val font = resolveFont(appContext, targetLang)

        val (source, downscaled) = decodeWithInfo(page)
        // ML Kit clients must be created on the main thread; creating them lazily
        // from a background thread races their native initialisation and fails.
        // The init provider should already have initialised ML Kit at startup,
        // but initialising explicitly is idempotent and covers configurations
        // where its component discovery did not run.
        withContext(Dispatchers.Main) {
            MlKitContext.initializeIfNeeded(appContext)
            recognizers
        }
        val recognised = recognise(source, appContext, ocrEngine)
        // An empty result would come back as the untouched page, which reads as
        // "nothing happened" — surface it instead.
        require(recognised.isNotEmpty()) { "no text detected on this page" }
        // Re-encoding a page that was not downscaled would only add a JPEG
        // generation and tens of milliseconds; the native core reads the
        // original bytes directly.
        val image = if (!downscaled && isNativeFormat(page)) page else encode(source)
        val linesJson = recognised.toJson()
        val translated = try {
            parseTranslated(
                nativeTranslateWithData(
                    image = image,
                    linesJson = linesJson,
                    targetLang = targetLang,
                    sourceLang = "auto",
                    translator = translator,
                    fontPath = font.absolutePath,
                    fontScale = 1f,
                    apiKey = apiKey,
                ),
            )
        } catch (e: Exception) {
            // The chosen engine failed (no credits, bad key, network...). Fall
            // back to the free keyless engine so the page still translates.
            if (translator == "google") throw e
            parseTranslated(
                nativeTranslateWithData(
                    image = image,
                    linesJson = linesJson,
                    targetLang = targetLang,
                    sourceLang = "auto",
                    translator = "google",
                    fontPath = font.absolutePath,
                    fontScale = 1f,
                    apiKey = "",
                ),
            )
        }
        translated
    }

    /**
     * Re-renders [page] with user-edited bubble translations (in-reader editor).
     * [page] is the original page image bytes.
     */
    suspend fun renderEdited(
        page: ByteArray,
        appContext: Context,
        bubbles: List<BubbleData>,
        targetLang: String,
    ): Bitmap = withContext(Dispatchers.Default) {
        check(isAvailable) { "native translation library is missing for this ABI" }
        val font = resolveFont(appContext, targetLang)
        val array = JSONArray()
        for (bubble in bubbles) {
            array.put(
                JSONObject()
                    .put("rect", JSONArray(bubble.rect.toList()))
                    .put("source", bubble.source)
                    .put("translation", bubble.translation),
            )
        }
        decode(nativeRenderEdited(page, array.toString(), targetLang, font.absolutePath))
    }

    private fun resolveFont(appContext: Context, targetLang: String): File {
        val bundled = if (targetLang == "ar") bundledArabicFont(appContext) else null
        val candidates = when {
            bundled != null -> listOf(bundled.absolutePath) + ARABIC_FONT_CANDIDATES
            targetLang == "ar" -> ARABIC_FONT_CANDIDATES
            else -> DEFAULT_FONT_CANDIDATES + ARABIC_FONT_CANDIDATES
        }
        val path = candidates.firstOrNull { File(it).exists() }
            ?: error("no font for this language on this device")
        return File(path)
    }

    private fun parseTranslated(json: String): Pair<Bitmap, List<BubbleData>> {
        val root = JSONObject(json)
        val bitmap = decode(Base64.decode(root.getString("pngBase64"), Base64.DEFAULT))
        val array = root.optJSONArray("bubbles") ?: JSONArray()
        val bubbles = List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val rect = item.getJSONArray("rect")
            BubbleData(
                rect = intArrayOf(rect.getInt(0), rect.getInt(1), rect.getInt(2), rect.getInt(3)),
                source = item.optString("source"),
                translation = item.optString("translation"),
            )
        }
        return bitmap to bubbles
    }

    private suspend fun recognise(bitmap: Bitmap, appContext: Context, ocrEngine: String): List<OcrLine> {
        if (ocrEngine == "ppocr") {
            return PpOcrEngine.recognize(appContext, bitmap).map { OcrLine(it.text, it.box) }
        }
        // Tall webtoon strips are OCRed in overlapping tiles; a single pass
        // over a very tall bitmap misses most of the smaller lettering.
        if (bitmap.height <= TILE_HEIGHT) {
            return recogniseTile(bitmap)
        }
        val lines = mutableListOf<OcrLine>()
        var top = 0
        while (top < bitmap.height) {
            val tileHeight = minOf(TILE_HEIGHT, bitmap.height - top)
            val tile = Bitmap.createBitmap(bitmap, 0, top, bitmap.width, tileHeight)
            for (line in recogniseTile(tile)) {
                val moved = OcrLine(
                    line.text,
                    intArrayOf(line.box[0], line.box[1] + top, line.box[2], line.box[3]),
                )
                val duplicate = lines.any { existing ->
                    existing.text == moved.text &&
                        kotlin.math.abs(centerX(existing) - centerX(moved)) < 6 &&
                        kotlin.math.abs(centerY(existing) - centerY(moved)) < 6
                }
                if (!duplicate) lines.add(moved)
            }
            if (tileHeight < TILE_HEIGHT) break
            top += TILE_HEIGHT - TILE_OVERLAP
        }
        return lines
    }

    private fun centerX(line: OcrLine): Int = line.box[0] + line.box[2] / 2

    private fun centerY(line: OcrLine): Int = line.box[1] + line.box[3] / 2

    /**
     * Runs the recognizers sequentially and stops at the first whose output
     * actually matches its script, so a typical page costs one inference
     * instead of four. Falls back to the longest output if none matches.
     */
    private suspend fun recogniseTile(bitmap: Bitmap): List<OcrLine> {
        var best: List<OcrLine> = emptyList()
        var bestCount = -1
        for (recognizer in recognizers) {
            val image = InputImage.fromBitmap(bitmap, 0)
            val lines = withTimeoutOrNull(15_000) {
                runCatching { recognizer.client.readLines(image) }.getOrDefault(emptyList())
            } ?: emptyList()
            if (scriptMatches(recognizer.script, lines)) return lines
            val count = lines.sumOf { it.characterCount }
            if (count > bestCount) {
                bestCount = count
                best = lines
            }
        }
        return best
    }

    private fun scriptMatches(script: Script, lines: List<OcrLine>): Boolean {
        val chars = lines.flatMap { it.text.toList() }.filter { !it.isWhitespace() }
        if (chars.size < 20) return false
        val matched = chars.count { c ->
            when (script) {
                Script.KOREAN -> c.code in 0xAC00..0xD7A3 || c.code in 0x1100..0x11FF
                Script.LATIN -> c.isLetter() && c.code < 0x250
                Script.JAPANESE -> c.code in 0x3040..0x30FF || c.code in 0x4E00..0x9FFF
                Script.CHINESE -> c.code in 0x4E00..0x9FFF
            }
        }
        return matched.toFloat() / chars.size >= 0.6f
    }

    private suspend fun TextRecognizer.readLines(image: InputImage): List<OcrLine> =
        suspendCancellableCoroutine { continuation ->
            process(image)
                .addOnSuccessListener { text ->
                    continuation.resume(
                        text.textBlocks.flatMap { block -> block.lines.mapNotNull { it.toOcrLine() } },
                    )
                }
                .addOnFailureListener { error -> continuation.resumeWithException(error) }
        }

    private fun Text.Line.toOcrLine(): OcrLine? {
        val box = boundingBox ?: return null
        if (text.isBlank() || box.width() <= 0 || box.height() <= 0) return null
        return OcrLine(text, intArrayOf(box.left, box.top, box.width(), box.height()))
    }

    private fun List<OcrLine>.toJson(): String {
        val array = JSONArray()
        for (line in this) {
            array.put(
                JSONObject()
                    .put("text", line.text)
                    .put("box", JSONArray(line.box.toList())),
            )
        }
        return array.toString()
    }

    @Volatile private var warmed = false

    /** Loads the OCR model ahead of the first page so that page does not pay for it. */
    suspend fun warmUp(appContext: Context) {
        if (warmed || !isAvailable) return
        warmed = true
        runCatching {
            withContext(Dispatchers.Main) {
                MlKitContext.initializeIfNeeded(appContext)
                recognizers
            }
            withContext(Dispatchers.Default) {
                val blank = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                withTimeoutOrNull(20_000) {
                    recognizers.first().client.readLines(InputImage.fromBitmap(blank, 0))
                }
            }
        }
    }

    private fun decodeWithInfo(bytes: ByteArray): Pair<Bitmap, Boolean> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sample = sampleSize(maxOf(bounds.outWidth, bounds.outHeight))
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: error("cannot decode the page image")
        return bitmap to (sample > 1)
    }

    private fun decode(bytes: ByteArray): Bitmap = decodeWithInfo(bytes).first

    /** Formats the native image crate decodes without a Kotlin re-encode. */
    private fun isNativeFormat(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        fun at(i: Int) = bytes[i].toInt() and 0xFF
        return when {
            at(0) == 0xFF && at(1) == 0xD8 -> true // JPEG
            at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47 -> true // PNG
            at(0) == 'G'.code && at(1) == 'I'.code && at(2) == 'F'.code -> true // GIF
            at(0) == 'B'.code && at(1) == 'M'.code -> true // BMP
            at(0) == 'I'.code && at(1) == 'I'.code && at(2) == 0x2A && at(3) == 0x00 -> true // TIFF LE
            at(0) == 'M'.code && at(1) == 'M'.code && at(2) == 0x00 && at(3) == 0x2A -> true // TIFF BE
            at(0) == 'R'.code && at(1) == 'I'.code && at(2) == 'F'.code && at(3) == 'F'.code &&
                at(8) == 'W'.code && at(9) == 'E'.code && at(10) == 'B'.code && at(11) == 'P'.code -> true // WebP
            else -> false
        }
    }

    private fun sampleSize(longest: Int): Int {
        var sample = 1
        while (longest / (sample * 2) >= MAX_DIMENSION) sample *= 2
        return sample
    }

    // JPEG for the JNI round trip: PNG encode/decode of a full page costs
    // seconds and megabytes that high-quality JPEG avoids.
    private fun encode(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().use { stream ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)
        stream.toByteArray()
    }

    /**
     * The bundled Cairo ExtraBold (OFL) copied out of assets on first use; its
     * heavier strokes stay readable at bubble sizes where system Naskh thins out.
     */
    private fun bundledArabicFont(context: Context): File? {
        val out = File(File(context.filesDir, "translation/fonts"), "Cairo-ExtraBold.ttf")
        if (out.exists() && out.length() > 0) return out
        return try {
            out.parentFile?.mkdirs()
            context.assets.open("fonts/Cairo-ExtraBold.ttf").use { input ->
                out.outputStream().use { input.copyTo(it) }
            }
            out.takeIf { it.exists() && it.length() > 0 }
        } catch (e: Exception) {
            null
        }
    }

    private data class OcrLine(val text: String, val box: IntArray) {
        val characterCount: Int = text.count { !it.isWhitespace() }
    }

    private external fun nativeTranslateWithData(
        image: ByteArray,
        linesJson: String,
        targetLang: String,
        sourceLang: String,
        translator: String,
        fontPath: String,
        fontScale: Float,
        apiKey: String,
    ): String

    private external fun nativeRenderEdited(
        image: ByteArray,
        bubblesJson: String,
        targetLang: String,
        fontPath: String,
    ): ByteArray
}
