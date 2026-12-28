package mihon.core.translation

import android.app.ActivityManager
import android.content.Context
import androidx.core.content.getSystemService
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.OkHttp
import okhttp3.zstd.Zstd
import okio.Buffer
import okio.HashingSource
import okio.appendingSink
import okio.blackholeSink
import okio.buffer
import okio.sink
import okio.source
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import kotlin.time.Duration

/**
 * The files translation runs on, which have to be downloaded once.
 */
@Inject
@SingleIn(AppScope::class)
class TranslationModels(
    private val context: Context,
    private val networkHelper: NetworkHelper,
) {

    // The files are too large for the time a call usually gets
    private val client by lazy { networkHelper.client.newBuilder().callTimeout(Duration.ZERO).build() }

    internal val directory = File(context.noBackupFilesDir, "translation")

    // Mozilla refuses to send files to browsers, which the app otherwise claims to be
    private val userAgent = "okhttp/${OkHttp.VERSION}"

    // The models have files in common
    private val fileAccess = Mutex()

    private val states = TranslationModel.entries.associateWith { MutableStateFlow<State>(State.Missing) }

    fun state(model: TranslationModel): StateFlow<State> = states.getValue(model)

    /**
     * The models this device can run, which only fit in the memory of 64-bit apps.
     */
    val supportedModels: List<TranslationModel> by lazy {
        buildList {
            if (LanguageModel.isSupported) add(TranslationModel.Quality)
            if (MozillaTranslator.isSupported) add(TranslationModel.Fast)
        }
    }

    val isSupported: Boolean get() = supportedModels.isNotEmpty()

    /**
     * The best model that this device runs at a usable speed.
     */
    val recommendedModel: TranslationModel by lazy {
        val memory = ActivityManager.MemoryInfo()
            .also { context.getSystemService<ActivityManager>()!!.getMemoryInfo(it) }
        val canRunQuality = memory.totalMem >= QUALITY_MEMORY_SIZE && canMultiplyFast()
        if (canRunQuality || TranslationModel.Fast !in supportedModels) {
            TranslationModel.Quality
        } else {
            TranslationModel.Fast
        }
    }

    /**
     * Returns whether everything [model] takes is there, and updates its [state] if it is.
     */
    suspend fun checkDownloaded(model: TranslationModel): Boolean = withContext(Dispatchers.IO) {
        val isDownloaded = model.allFiles.all { it.isDownloaded }
        if (isDownloaded) states.getValue(model).value = State.Ready
        isDownloaded
    }

    /**
     * Downloads what's missing for [model], going on where an earlier download stopped.
     *
     * @throws IOException when that isn't possible, like without a connection or enough storage
     */
    suspend fun download(model: TranslationModel) = withContext(Dispatchers.IO) {
        val state = states.getValue(model)
        try {
            state.value = State.Downloading(0f)
            fileAccess.withLock {
                deleteUnknown()
                downloadMissing(model) { state.value = State.Downloading(it) }
            }
            state.value = State.Ready
        } catch (e: CancellationException) {
            state.value = State.Stopped
            throw e
        } catch (e: HttpException) {
            state.value = State.Stopped
            throw IOException(e)
        } catch (e: IOException) {
            state.value = State.Stopped
            throw e
        }
    }

    /**
     * Deletes what only [model] takes, for the storage it takes up. It has to be downloaded again to be used.
     */
    suspend fun delete(model: TranslationModel) = withContext(Dispatchers.IO) {
        fileAccess.withLock {
            states.getValue(model).value = State.Missing
            val isLast = states.values.none { it.value == State.Ready }
            val files = if (isLast) model.allFiles else model.files
            files.forEach {
                File(directory, it.path).delete()
                File(directory, it.partialPath).delete()
            }
        }
    }

    /** Deletes the models of earlier versions, which take up a lot of space. */
    private fun deleteUnknown() {
        val known = TranslationModel.entries.flatMap { it.allFiles }.flatMap { listOf(it.path, it.partialPath) }
        directory.walkBottomUp()
            .filter { it.isFile && it.relativeTo(directory).path !in known }
            .forEach { it.delete() }
    }

    private suspend fun downloadMissing(model: TranslationModel, onProgress: (Float) -> Unit) {
        var finishedSize = 0L
        model.allFiles.forEach { file ->
            if (!file.isDownloaded) {
                download(file) { downloadedSize ->
                    onProgress((finishedSize + downloadedSize).toFloat() / model.downloadSize)
                }
            }
            finishedSize += file.size
        }
    }

    private suspend fun download(file: TranslationFile, onProgress: (downloadedSize: Long) -> Unit) {
        val partial = File(directory, file.partialPath)
        partial.parentFile!!.mkdirs()
        if (partial.length() < file.size) {
            val headers = Headers.headersOf("Range", "bytes=${partial.length()}-", "User-Agent", userAgent)
            client.newCall(GET(file.url, headers)).awaitSuccess().use { response ->
                val isContinued = response.code == HttpURLConnection.HTTP_PARTIAL
                var downloadedSize = if (isContinued) partial.length() else 0L
                val sink = if (isContinued) partial.appendingSink() else partial.sink()
                sink.buffer().use {
                    val source = response.body.source()
                    val chunk = Buffer()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val readSize = source.read(chunk, CHUNK_SIZE)
                        if (readSize == -1L) break
                        it.write(chunk, readSize)
                        downloadedSize += readSize
                        onProgress(downloadedSize)
                    }
                }
            }
        }
        if (hashOf(partial) != file.sha256) {
            partial.delete()
            throw IOException("${file.url} isn't the expected file")
        }
        val target = File(directory, file.path)
        if (file.isCompressed) {
            // Without its full size, it doesn't count as downloaded if this is interrupted
            Zstd.decompress(partial.source().buffer()).use { content ->
                target.sink().buffer().use { it.writeAll(content) }
            }
            partial.delete()
        } else if (!partial.renameTo(target)) {
            throw IOException("Unable to save ${file.path}")
        }
    }

    private fun hashOf(file: File): String {
        return HashingSource.sha256(file.source()).use {
            it.buffer().readAll(blackholeSink())
            it.hash.hex()
        }
    }

    /** Files can end up empty when the device turns off before they're written to its storage. */
    private val TranslationFile.isDownloaded get() = File(directory, path).length() == decompressedSize

    private val TranslationModel.allFiles get() = readingFiles + files

    private val TranslationFile.partialPath get() = "$path.part"

    sealed interface State {
        data object Missing : State
        data class Downloading(val progress: Float) : State
        data object Ready : State
        data object Stopped : State
    }

    private companion object {
        const val CHUNK_SIZE = 1L shl 16

        /** What devices sold with 6 GB have left. The rest is for Android and other apps, which it'd close otherwise. */
        const val QUALITY_MEMORY_SIZE = 5_000_000_000
    }
}
