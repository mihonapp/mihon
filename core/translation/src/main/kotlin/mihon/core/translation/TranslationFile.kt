package mihon.core.translation

/**
 * A file translation needs, downloaded to [path] in the models directory. [size] and [sha256] are the download's, which is
 * [decompressedSize] after decompressing it.
 */
internal class TranslationFile(
    val path: String,
    val url: String,
    val size: Long,
    val sha256: String,
    val decompressedSize: Long = size,
) {
    val isCompressed get() = url.endsWith(".zst")
}

private const val HUGGING_FACE = "https://huggingface.co"
private const val MANGA_OCR = "$HUGGING_FACE/Kellenok/PP-OCRv6_manga/resolve/d65838996a00ef6b1c73ca3a700d7a8c5fbbef8a"
private const val BUBBLE_OCR =
    "$HUGGING_FACE/muscgab/manga-ocr-charspot-v2-tiny/resolve/f564cb2ce7cdda3b6ea28bb2ec9c9a294d5cdcd6"
private const val KOREAN_OCR =
    "$HUGGING_FACE/PaddlePaddle/korean_PP-OCRv5_mobile_rec_onnx/resolve/5c6f574b8e2230adf4287b33e736d71b9fabd28e"
private const val BUBBLES = "$HUGGING_FACE/drmzero/ascon-bubble/resolve/ea8c5749e09d744c1ef77ab0dfe9c6e275db2dab"
private const val PLAMO_TRANSLATE =
    "$HUGGING_FACE/pfnet/plamo-3-translate-0.8b-GGUF/resolve/437115d67f543bcf630eac1cdc0735f8cdee4b2e"
private const val MOZILLA =
    "https://firefox-settings-attachments.cdn.mozilla.net/main-workspace/translations-models-v2"

internal const val BUBBLE_DETECTOR = "bubbles.onnx"
internal const val LINE_DETECTOR = "lines.onnx"
internal const val MANGA_RECOGNIZER = "manga.onnx"
internal const val MANGA_CHARACTERS = "manga.txt"
internal const val BUBBLE_RECOGNIZER = "japanese-tiny.onnx"
internal const val BUBBLE_CHARACTERS = "japanese.json"
internal const val KOREAN_RECOGNIZER = "korean.onnx"
internal const val KOREAN_CONFIG = "korean.yml"
internal const val LANGUAGE_MODEL = "plamo-3-translate.gguf"

/** What finds and reads the text on pages, whichever model translates it. */
internal val readingFiles = listOf(
    TranslationFile(
        path = BUBBLE_DETECTOR,
        url = "$BUBBLES/ascon-bubble-tiny-int8.onnx",
        size = 5_591_095,
        sha256 = "50801cf1f07cb3bdb72ef5cef946f7107004d1cddf099c3b08902e95f4038d64",
    ),
    TranslationFile(
        path = LINE_DETECTOR,
        url = "$MANGA_OCR/det/manga_det.onnx",
        size = 1_816_958,
        sha256 = "97c434ae8deaad83513fb132b605d5085a3af8ffac2cb15e2aa096815c206172",
    ),
    TranslationFile(
        path = MANGA_RECOGNIZER,
        url = "$MANGA_OCR/rec/manga_rec.onnx",
        size = 21_334_702,
        sha256 = "5288bd221a9a047c6b7d1ff56bb98de8c875fb613df98ebe8754946448bda540",
    ),
    TranslationFile(
        path = MANGA_CHARACTERS,
        url = "$MANGA_OCR/ppocrv6_dict.txt",
        size = 76_327,
        sha256 = "4f0f8971ecb95e3a4d278985d6eaac154413e81fda0b4c941db17389580e9e9b",
    ),
    TranslationFile(
        path = KOREAN_RECOGNIZER,
        url = "$KOREAN_OCR/inference.onnx",
        size = 13_418_787,
        sha256 = "92f0b7785e64fc9090106a241cf4c1eb97472824558272751b88a2a4476d3a08",
    ),
    TranslationFile(
        path = KOREAN_CONFIG,
        url = "$KOREAN_OCR/inference.yml",
        size = 96_039,
        sha256 = "f757fa1c40e99edcf27e9cce879b93eb2a51fa46f5ef39095689b8c37dd75998",
    ),
    TranslationFile(
        path = BUBBLE_RECOGNIZER,
        url = "$BUBBLE_OCR/model_fast.onnx",
        size = 21_543_103,
        sha256 = "e83c9da57fb56760771a24413393191ac7e9d19ed9a980c38a5e962dcb452b5c",
    ),
    TranslationFile(
        path = BUBBLE_CHARACTERS,
        url = "$BUBBLE_OCR/vocab.json",
        size = 62_244,
        sha256 = "9f72fc7852b1432bcb61b3b94b2e4cd8abef52b01e9051550a6a3070e2b314d5",
    ),
)

internal val plamoFiles = listOf(
    TranslationFile(
        path = LANGUAGE_MODEL,
        url = "$PLAMO_TRANSLATE/plamo-3-translate-0.8b-Q4_0.gguf",
        size = 547_543_232,
        sha256 = "33deed2822f799de4d15bb03bea1ac40efa7d663d9239ee54cc7f65f5ab92917",
    ),
)

internal val mozillaFiles = listOf(
    TranslationFile(
        path = "ja/model.jaen.intgemm.alphas.bin",
        url = "$MOZILLA/74c6f502-909a-4683-a5f3-e1283ad086a9.zst",
        size = 31_973_916,
        sha256 = "dadb385632174c77ab57c130c9e3cab1cd1a6874fe85b799a8b0af439fe78c91",
        decompressedSize = 43_977_787,
    ),
    TranslationFile(
        path = "ja/lex.50.50.jaen.s2t.bin",
        url = "$MOZILLA/55f9a9f0-891f-448b-85b7-d62488b45b1e.zst",
        size = 3_359_102,
        sha256 = "571403c44adfa4d545e9e4d537e0e7e56ab6bc3858669db7545c70b0bf39f31e",
        decompressedSize = 9_348_172,
    ),
    TranslationFile(
        path = "ja/vocab.jaen.spm",
        url = "$MOZILLA/9c331ae2-c079-425a-908b-c1a3192dcfaa.zst",
        size = 617_539,
        sha256 = "f41f32e36f879643a47fedbd0616fa12f416da62e23af8620ee4fc7705217acc",
        decompressedSize = 1_443_222,
    ),
    TranslationFile(
        path = "ko/model.koen.intgemm.alphas.bin",
        url = "$MOZILLA/f4de8251-2ac0-4a4d-b0d4-d229ef050314.zst",
        size = 31_458_175,
        sha256 = "439031098a88a1975b0d3bfaccf99ea5a6c8448345a54e64ac9e1f032af07e7f",
        decompressedSize = 43_977_787,
    ),
    TranslationFile(
        path = "ko/lex.50.50.koen.s2t.bin",
        url = "$MOZILLA/fbd16dc3-f550-4754-9b0b-ba88120ff8cc.zst",
        size = 3_119_058,
        sha256 = "e09289af785ede03003a4ba0671095711211e203a0c10b966be0bb61d7c62010",
        decompressedSize = 8_617_516,
    ),
    TranslationFile(
        path = "ko/vocab.koen.spm",
        url = "$MOZILLA/38107fa5-ef4b-4eb8-b6a7-8ef468b61121.zst",
        size = 595_536,
        sha256 = "0ada2b1c9fde85c727ee88d702d1444f9ae427fa85a5bc269035b936ba4a6673",
        decompressedSize = 1_410_063,
    ),
    TranslationFile(
        path = "zh/model.zhen.intgemm.alphas.bin",
        url = "$MOZILLA/8bb74789-fad9-40e0-8f49-d3e017106138.zst",
        size = 32_186_434,
        sha256 = "37af47d465cd0bfdf5cf3c6452e860c6682519a7109f86c33cf5f332a3f4cfa4",
        decompressedSize = 43_977_787,
    ),
    TranslationFile(
        path = "zh/lex.50.50.zhen.s2t.bin",
        url = "$MOZILLA/a2261cbe-7fe7-498d-a128-c08d918b42fc.zst",
        size = 3_427_789,
        sha256 = "59d9e4341d8cd4403ea1d12fc54c6100c4f25a7529df1f21f3d35952808e7d45",
        decompressedSize = 9_219_192,
    ),
    TranslationFile(
        path = "zh/vocab.zhen.spm",
        url = "$MOZILLA/369efa59-d98e-4aa9-8a91-363ba16c3ba7.zst",
        size = 611_595,
        sha256 = "4f9c18c3665d995845a4e3ff71476a881a2c4257a5caf88a042237f4d1f14e58",
        decompressedSize = 1_359_697,
    ),
)
