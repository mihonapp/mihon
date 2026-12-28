package mihon.core.translation

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtLoggingLevel
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.util.system.logcat
import java.io.File
import kotlin.math.max
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlin.time.measureTimedValue

/**
 * Translates the Japanese, Korean and Chinese text on manga pages to English, on the device.
 */
@Inject
@SingleIn(AppScope::class)
class PageTranslator(
    private val context: Context,
    private val models: TranslationModels,
    @AppCoroutineScope private val appScope: CoroutineScope,
) {

    // One page at a time, as each already uses several cores
    private val mutex = Mutex()

    private var textReader: Deferred<TextReader>? = null
    private var textTranslator: Deferred<TextTranslator>? = null
    private var translatorModel: TranslationModel? = null

    /** What was found on the last pages, as a page is loaded again whenever it's scrolled to. */
    private val readPages = LruCache<Any, ReadPage>(100)

    /**
     * Starts loading what it takes to translate with [model], so that the first page doesn't have to wait as long for it.
     */
    suspend fun load(model: TranslationModel) {
        mutex.withLock { startLoading(model) }
    }

    private suspend fun startLoading(model: TranslationModel) {
        if (translatorModel != model) closeTranslator()
        translatorModel = model
        textReader = textReader.orLoad { TextReader.load(models.directory) }
        textTranslator = textTranslator.orLoad {
            when (model) {
                TranslationModel.Quality -> LanguageModelTranslator(models.directory)
                TranslationModel.Fast -> MozillaTranslator.load(context, models.directory)
            }
        }
    }

    /** Loading goes on when the page that needs it is left, and starts again if it failed before. */
    private fun <T> Deferred<T>?.orLoad(load: suspend () -> T): Deferred<T> {
        return this?.takeUnless { it.isCancelled } ?: appScope.async(Dispatchers.Default) { load() }
    }

    private suspend fun <T> Deferred<T>?.awaitLoaded(onProgress: (TranslationProgress) -> Unit): T {
        val loading = checkNotNull(this)
        if (!loading.isCompleted) onProgress(TranslationProgress.LoadingModels)
        return loading.await()
    }

    /**
     * Translates the text on [page] with [model] piece by piece, starting with what's read first. Collecting it again
     * continues with what's missing after what was translated before. [sourceLanguage] is the language of its source, for
     * pages that could be in more than one.
     */
    fun translate(
        page: PageImage,
        model: TranslationModel,
        sourceLanguage: String,
        onProgress: (TranslationProgress) -> Unit,
    ): Flow<TranslatedArea> = flow {
        val image by lazy { page.decode()?.rotate(-page.rotation) }
        val letterer by lazy { image?.let(::PageLetterer) }
        val shownIndices = mutableSetOf<Int>()
        suspend fun showNew(readPage: ReadPage) {
            for ((index, translation) in readPage.translations) {
                if (!shownIndices.add(index)) continue
                val shownImage = image ?: return
                val text = letteringFor(translation) ?: continue
                val area = letterer?.draw(Lettering(readPage.texts[index].block, text)) ?: return
                val patch = shownImage.crop(area, page.rotation.toFloat())
                emit(patch.placedLike(area, shownImage, page.rotation))
            }
        }

        // What's known already doesn't have to wait for another page
        val key = page.id to model
        var readPage = readPages[key]?.also { showNew(it) }
        if (readPage?.isDone != true) {
            onProgress(TranslationProgress.Waiting)
            mutex.withLock {
                readPage = readPages[key] ?: image?.let { read(it, model, sourceLanguage, onProgress) }
                    ?.also { readPages.put(key, it) }
                readPage?.let {
                    showNew(it)
                    translateMissing(it, model, onProgress) { showNew(it) }
                }
            }
        }
        onProgress(readPage?.toProgress() ?: TranslationProgress.NoText)
    }
        .catch { e ->
            logcat(LogPriority.ERROR, e) { "Unable to translate a page" }
            onProgress(TranslationProgress.Failed(e.message ?: e.javaClass.simpleName))
        }
        .flowOn(Dispatchers.Default)

    private suspend fun translateMissing(
        page: ReadPage,
        model: TranslationModel,
        onProgress: (TranslationProgress) -> Unit,
        onTranslated: suspend () -> Unit,
    ) {
        if (page.isDone) return
        startLoading(model)
        val translator = textTranslator.awaitLoaded(onProgress)
        onProgress(TranslationProgress.Translating(page.translations.size, page.texts.size))
        val missingIndices = page.texts.indices - page.translations.keys
        var start = TimeSource.Monotonic.markNow()
        translator.translate(page.texts.map { it.text }, page.language, missingIndices) { index, translation ->
            page.translationDuration += start.elapsedNow()
            start = TimeSource.Monotonic.markNow()
            if (page.translations.isEmpty()) page.firstTranslationDuration = page.translationDuration
            page.translations += index to translation
            onProgress(TranslationProgress.Translating(page.translations.size, page.texts.size))
            onTranslated()
        }
    }

    private suspend fun read(
        image: Bitmap,
        model: TranslationModel,
        sourceLanguage: String,
        onProgress: (TranslationProgress) -> Unit,
    ): ReadPage {
        startLoading(model)
        return textReader.awaitLoaded(onProgress).read(image, sourceLanguage, onProgress)
    }

    /**
     * Frees the memory the models take.
     */
    suspend fun close() {
        mutex.withLock {
            textReader?.awaitUnlessFailed()?.close()
            textReader = null
            closeTranslator()
        }
    }

    private suspend fun closeTranslator() {
        textTranslator?.awaitUnlessFailed()?.close()
        textTranslator = null
        translatorModel = null
    }

    private suspend fun <T> Deferred<T>.awaitUnlessFailed(): T? {
        join()
        return if (isCancelled) null else await()
    }
}

private class ReadPage(
    val language: Language,
    val texts: List<ReadText>,
    val findingDuration: Duration,
    val readingDuration: Duration,
) {
    /** The ones that are done so far, by the index of their text. */
    @Volatile
    var translations = emptyMap<Int, String>()
    var firstTranslationDuration = Duration.ZERO
    var translationDuration = Duration.ZERO

    val isDone get() = translations.size == texts.size

    fun toProgress(): TranslationProgress {
        if (texts.isEmpty()) return TranslationProgress.NoText
        return TranslationProgress.Finished(
            language = language,
            textCount = texts.size,
            findingDuration = findingDuration,
            readingDuration = readingDuration,
            firstTranslationDuration = firstTranslationDuration,
            translationDuration = translationDuration,
        )
    }
}

internal class ReadText(val block: TextBlock, val text: String)

/**
 * What the models that read text run in. They share their threads, as only one of them runs at a time.
 */
private val environment by lazy {
    OrtEnvironment.ThreadingOptions().use { options ->
        options.setGlobalIntraOpNumThreads(fastCoreCount)
        // Threads that wait for others would keep their core busy, which takes about as much power as working
        options.setGlobalSpinControl(false)
        OrtEnvironment.getEnvironment(OrtLoggingLevel.ORT_LOGGING_LEVEL_WARNING, "PageTranslator", options)
    }
}

/**
 * Finds and reads the text on pages.
 */
private class TextReader(
    private val options: OrtSession.SessionOptions,
    private val detector: TextDetector,
    private val mangaRecognizer: TextRecognizer,
    private val bubbleRecognizer: BubbleRecognizer,
    private val koreanRecognizer: Lazy<TextRecognizer>,
) : AutoCloseable {

    /** Returns the texts in the order they're read in. */
    suspend fun read(
        page: Bitmap,
        sourceLanguage: String,
        onProgress: (TranslationProgress) -> Unit,
    ): ReadPage {
        onProgress(TranslationProgress.FindingText)
        val (blocks, findingDuration) = measureTimedValue { detector.detect(page) }
        val (readText, readingDuration) = measureTimedValue { read(page, blocks, sourceLanguage, onProgress) }
        val (language, texts) = readText
        return ReadPage(language, texts, findingDuration, readingDuration)
    }

    private suspend fun read(
        page: Bitmap,
        blocks: List<TextBlock>,
        sourceLanguage: String,
        onProgress: (TranslationProgress) -> Unit,
    ): Pair<Language, List<ReadText>> {
        val mangaReader = LineReader(page, mangaRecognizer)
        val koreanReader = lazy { LineReader(page, koreanRecognizer.value) }
        val samples = blocks.flatMap { it.lines }
            .sortedByDescending { max(it.width, it.height).toFloat() / it.thickness }
            .take(LANGUAGE_SAMPLE_COUNT)
        val language = when {
            // Mostly takes a single line, while the checks after this take several
            samples.any { mangaReader.read(it).hasKana(CERTAIN_CONFIDENCE) } -> Language.Japanese
            samples.isNotEmpty() && isKorean(samples, mangaReader, koreanReader) -> Language.Korean
            isJapanese(blocks, mangaReader, sourceLanguage) -> Language.Japanese
            else -> Language.Chinese
        }
        val pageBox = Box(0, 0, page.width, page.height)
        val texts = inPageOrder(blocks, pageBox, isRightToLeft = language == Language.Japanese)
            .mapIndexedNotNull { index, block ->
                currentCoroutineContext().ensureActive()
                onProgress(TranslationProgress.ReadingText(index, blocks.size))
                val lines = when (language) {
                    Language.Japanese -> listOf(bubbleRecognizer.recognize(page, block.textArea(page)))
                    Language.Korean -> block.lines.map(koreanReader.value::read)
                    Language.Chinese -> block.lines.map(mangaReader::read)
                }
                val text = prepareForTranslation(
                    lines = lines.filter { it.confidence >= MIN_CONFIDENCE }.map { it.text },
                    language = language,
                )
                if (text.isTranslatable()) ReadText(block, text) else null
            }
        return language to texts
    }

    private fun TextBlock.textArea(page: Bitmap): Box {
        val margin = lines.maxOf { it.thickness } / 6
        return (lines + furigana).reduce(Box::union).expand(margin).intersect(Box(0, 0, page.width, page.height))
    }

    /** Only Japanese has kana, which a few lines without any don't rule out. */
    private fun isJapanese(blocks: List<TextBlock>, mangaReader: LineReader, sourceLanguage: String): Boolean {
        return sourceLanguage == Language.Japanese.code ||
            blocks.any { block -> block.lines.any { line -> mangaReader.read(line).hasKana(MIN_CONFIDENCE) } }
    }

    private fun RecognizedText.hasKana(minConfidence: Float): Boolean {
        return confidence >= minConfidence && text.any { it.isKana() }
    }

    /** Tells by which recognizer is surer of [samples], as neither knows the other's characters. */
    private fun isKorean(samples: List<Box>, mangaReader: LineReader, koreanReader: Lazy<LineReader>): Boolean {
        val mangaConfidence = samples.map { mangaReader.read(it).confidence }.average()
        if (mangaConfidence > CERTAIN_CONFIDENCE) return false
        val korean = samples.map { koreanReader.value.read(it) }
        return korean.any { line -> line.text.any { it.isHangul() } } &&
            korean.map { it.confidence }.average() > mangaConfidence
    }

    override fun close() {
        detector.close()
        mangaRecognizer.close()
        bubbleRecognizer.close()
        if (koreanRecognizer.isInitialized()) koreanRecognizer.value.close()
        options.close()
    }

    companion object {
        private const val MIN_CONFIDENCE = 0.6f
        private const val CERTAIN_CONFIDENCE = 0.95f
        private const val LANGUAGE_SAMPLE_COUNT = 4

        /** Loads the models from [directory], all at once. */
        suspend fun load(directory: File): TextReader = coroutineScope {
            val options = OrtSession.SessionOptions().apply { disablePerSessionThreads() }
            val detector = async { TextDetector(environment, options, directory) }
            val mangaRecognizer = async {
                TextRecognizer(
                    environment = environment,
                    options = options,
                    model = File(directory, MANGA_RECOGNIZER),
                    characters = File(directory, MANGA_CHARACTERS).readLines(),
                    verticalRatio = 1f,
                )
            }
            val bubbleRecognizer = async { BubbleRecognizer(environment, options, directory) }
            val koreanRecognizer = lazy {
                TextRecognizer(
                    environment = environment,
                    options = options,
                    model = File(directory, KOREAN_RECOGNIZER),
                    characters = readCharacterDictionary(File(directory, KOREAN_CONFIG).readText()),
                    verticalRatio = 1.5f,
                )
            }
            TextReader(
                options = options,
                detector = detector.await(),
                mangaRecognizer = mangaRecognizer.await(),
                bubbleRecognizer = bubbleRecognizer.await(),
                koreanRecognizer = koreanRecognizer,
            )
        }
    }
}

/** Reads each line of [page] only once. */
private class LineReader(private val page: Bitmap, private val recognizer: TextRecognizer) {

    private val readings = mutableMapOf<Box, RecognizedText>()

    fun read(line: Box) = readings.getOrPut(line) { recognizer.recognize(page, line) }
}
