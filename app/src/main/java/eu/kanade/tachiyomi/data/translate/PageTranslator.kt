package eu.kanade.tachiyomi.data.translate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.TextRecognizerOptionsInterface
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
    private const val MAX_DIMENSION = 3000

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

    // Every bundled model is tried at once because the source script isn't known
    // before reading the page, and the wrong model returns far less text.
    private val recognizers: List<TextRecognizer> by lazy {
        val options: List<TextRecognizerOptionsInterface> = listOf(
            KoreanTextRecognizerOptions.Builder().build(),
            ChineseTextRecognizerOptions.Builder().build(),
            JapaneseTextRecognizerOptions.Builder().build(),
            TextRecognizerOptions.Builder().build(),
        )
        options.map { TextRecognition.getClient(it) }
    }

    suspend fun translate(
        page: ByteArray,
        targetLang: String = TARGET_LANGUAGE,
        translator: String = TRANSLATOR,
        apiKey: String = "",
    ): Bitmap = withContext(Dispatchers.Default) {
        check(isAvailable) { "native translation library is missing for this ABI" }
        val candidates = if (targetLang == "ar") {
            ARABIC_FONT_CANDIDATES
        } else {
            DEFAULT_FONT_CANDIDATES + ARABIC_FONT_CANDIDATES
        }
        val font = candidates.firstOrNull { File(it).exists() }
            ?: error("no font for this language on this device")

        val source = decode(page)
        val recognised = recognise(source)
        // An empty result would come back as the untouched page, which reads as
        // "nothing happened" — surface it instead.
        require(recognised.isNotEmpty()) { "no text detected on this page" }
        val translated = nativeTranslate(
            image = encode(source),
            linesJson = recognised.toJson(),
            targetLang = targetLang,
            sourceLang = "auto",
            translator = translator,
            fontPath = font,
            fontScale = 1f,
            apiKey = apiKey,
        )
        decode(translated)
    }

    private suspend fun recognise(bitmap: Bitmap): List<OcrLine> {
        val image = InputImage.fromBitmap(bitmap, 0)
        val candidates = coroutineScope {
            recognizers.map { recognizer ->
                async {
                    runCatching { recognizer.readLines(image) }
                        .getOrDefault(emptyList())
                }
            }.awaitAll()
        }
        val best = candidates.maxByOrNull { lines -> lines.sumOf { it.characterCount } }
        return best ?: emptyList()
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

    private fun decode(bytes: ByteArray): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(maxOf(bounds.outWidth, bounds.outHeight))
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            ?: error("cannot decode the page image")
    }

    private fun sampleSize(longest: Int): Int {
        var sample = 1
        while (longest / (sample * 2) >= MAX_DIMENSION) sample *= 2
        return sample
    }

    private fun encode(bitmap: Bitmap): ByteArray = ByteArrayOutputStream().use { stream ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        stream.toByteArray()
    }

    private data class OcrLine(val text: String, val box: IntArray) {
        val characterCount: Int = text.count { !it.isWhitespace() }
    }

    private external fun nativeTranslate(
        image: ByteArray,
        linesJson: String,
        targetLang: String,
        sourceLang: String,
        translator: String,
        fontPath: String,
        fontScale: Float,
        apiKey: String,
    ): ByteArray
}
