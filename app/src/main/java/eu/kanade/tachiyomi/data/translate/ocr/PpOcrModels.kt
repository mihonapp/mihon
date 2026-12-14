package eu.kanade.tachiyomi.data.translate.ocr

import android.content.Context
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * On-demand OCR model files, downloaded from the fork's models-v1 release and
 * verified by SHA-256 before use. Nothing model-sized ships inside the APK.
 *
 * PP-OCRv6 Small LiteRT files: litert-community/PP-OCRv6-Small-LiteRT, Apache-2.0.
 * Korean recognition: PaddlePaddle/korean_PP-OCRv5_mobile_rec_onnx, Apache-2.0.
 */
object PpOcrModels {

    data class Spec(val filename: String, val sha256: String)

    val DET = Spec(
        "ppocrv6_small_det_640_fp32.tflite",
        "ec9430b6e592ffb28e83b6bab539262a30d267d2475c136b193926ad83835768",
    )
    val REC_320 = Spec(
        "ppocrv6_small_rec_320_fp32.tflite",
        "569bae77214a57476106ae66996f4ba4ef3ac66f81d150966c44e31a8fb0ae36",
    )
    val REC_640 = Spec(
        "ppocrv6_small_rec_640_fp32.tflite",
        "904c9a589763123d8a4c01d205c78669cfe3723b2a23b2221bdeb26fccc66a5d",
    )
    val REC_960 = Spec(
        "ppocrv6_small_rec_960_fp32.tflite",
        "cc72f0f41729e0e5d66194ff657d25cdd10646a2066a780e01b13357135e553e",
    )
    val CHARACTERS = Spec(
        "characters.json",
        "9c89db8aa95ad30c83ee305d53d366c6bba3f85ff2eab0375ef345fd50b0674a",
    )
    val KOREAN_ONNX = Spec(
        "inference.onnx",
        "92f0b7785e64fc9090106a241cf4c1eb97472824558272751b88a2a4476d3a08",
    )
    val KOREAN_DICT = Spec(
        "korean_dict.txt",
        "2193f5dd0c62a4f268902b5d96dadfec3908d299afa9a6e5cad2c6a96c772828",
    )

    val ALL = listOf(DET, REC_320, REC_640, REC_960, CHARACTERS, KOREAN_ONNX, KOREAN_DICT)

    private const val BASE_URL = "https://github.com/madouiqwe/mihon/releases/download/models-v1/"

    fun directory(context: Context): File =
        File(context.filesDir, "translation/models").apply { mkdirs() }

    fun file(context: Context, spec: Spec): File = File(directory(context), spec.filename)

    fun isReady(context: Context, spec: Spec): Boolean =
        file(context, spec).takeIf { it.exists() }?.let { sha256(it) == spec.sha256 } == true

    /** Blocking; call from a background thread. Missing or corrupt files are (re)downloaded. */
    fun ensureDownloaded(context: Context, specs: List<Spec> = ALL) {
        for (spec in specs) {
            if (!isReady(context, spec)) download(context, spec)
        }
    }

    private fun download(context: Context, spec: Spec) {
        val out = file(context, spec)
        val tmp = File(out.parentFile, spec.filename + ".tmp")
        val request = Request.Builder().url(BASE_URL + spec.filename).build()
        DOWNLOAD_CLIENT.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "model download failed for ${spec.filename}: HTTP ${response.code}" }
            val body = response.body ?: error("empty model download: ${spec.filename}")
            tmp.outputStream().use { body.byteStream().copyTo(it) }
        }
        check(sha256(tmp) == spec.sha256) { "model checksum mismatch: ${spec.filename}" }
        tmp.renameTo(out)
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { stream ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    private val DOWNLOAD_CLIENT = OkHttpClient()
}
