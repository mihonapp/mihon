package mihon.desktop.ui.reader

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mihon.core.archive.ArchiveReader
import mihon.core.archive.EpubReader
import mihon.core.archive.archiveReader
import mihon.core.archive.epubReader
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.util.toSChapter
import okio.buffer
import org.jetbrains.skia.Image
import tachiyomi.core.common.storage.PlatformFile
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import kotlin.concurrent.Volatile

data class ReaderPage(
    val index: Int,
    val label: String,
    internal val remotePage: Page? = null,
    internal val localEntryName: String? = null,
    internal val localFile: PlatformFile? = null,
)

class ReaderPageLoader(
    private val container: DesktopAppContainer,
    private val manga: Manga,
    private val chapter: Chapter,
    private val maxCachedPages: Int = DEFAULT_MAX_CACHED_PAGES,
) : AutoCloseable {

    private val listMutex = Mutex()
    private val cacheMutex = Mutex()
    private val archiveMutex = Mutex()
    private val bitmapCache = LinkedHashMap<Int, ImageBitmap>(maxCachedPages + 1, 0.75f, true)

    private var cachedPages: List<ReaderPage>? = null
    private var archiveReader: ArchiveReader? = null
    private var epubReader: EpubReader? = null
    private var onlineSource: Source? = null

    @Volatile
    private var closed = false

    suspend fun loadPageList(): List<ReaderPage> {
        check(!closed) { "ReaderPageLoader já foi fechado." }
        cachedPages?.let { return it }

        return listMutex.withLock {
            check(!closed) { "ReaderPageLoader já foi fechado." }
            cachedPages?.let { return@withLock it }

            val loaded = withContext(Dispatchers.IO) {
                val sChapter = chapter.toSChapter()
                if (manga.source == LocalSource.ID) {
                    loadLocalPages(container.localSource.getFormat(sChapter))
                } else {
                    val source = container.sourceManager.get(manga.source)
                        ?: throw IllegalStateException("Fonte não instalada (ID ${manga.source}).")
                    onlineSource = source
                    source.getPageList(sChapter).mapIndexed { index, page ->
                        ReaderPage(
                            index = index,
                            label = "Página ${index + 1}",
                            remotePage = page,
                        )
                    }
                }
            }
            cachedPages = loaded
            loaded
        }
    }

    suspend fun loadPageBitmap(index: Int): ImageBitmap {
        check(!closed) { "ReaderPageLoader já foi fechado." }

        cacheMutex.withLock {
            bitmapCache[index]?.let { return it }
        }

        val pageList = loadPageList()
        val page = pageList.getOrElse(index) {
            throw IndexOutOfBoundsException("Página $index fora do intervalo (0..${pageList.lastIndex})")
        }

        val bytes = withContext(Dispatchers.IO) {
            loadPageBytes(page)
        }
        check(!closed) { "ReaderPageLoader já foi fechado." }

        val bitmap = withContext(Dispatchers.Default) {
            Image.makeFromEncoded(bytes).toComposeImageBitmap()
        }

        cacheMutex.withLock {
            if (closed) {
                bitmapCache.clear()
            } else {
                bitmapCache[index] = bitmap
                while (bitmapCache.size > maxCachedPages) {
                    val eldestKey = bitmapCache.keys.firstOrNull() ?: break
                    val _ = bitmapCache.remove(eldestKey)
                }
            }
        }
        return bitmap
    }

    fun prefetch(
        scope: CoroutineScope,
        currentIndex: Int,
        lookahead: Int = DEFAULT_PREFETCH_LOOKAHEAD,
    ) {
        if (closed || lookahead <= 0) return
        val totalPages = cachedPages?.size ?: return
        val start = (currentIndex + 1).coerceAtLeast(0)
        val end = (currentIndex + lookahead).coerceAtMost(totalPages - 1)
        if (start > end) return

        for (targetIndex in start..end) {
            scope.launch(Dispatchers.IO) {
                try {
                    val alreadyCached = cacheMutex.withLock { bitmapCache.containsKey(targetIndex) }
                    if (!alreadyCached && !closed) {
                        val _ = loadPageBitmap(targetIndex)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    // Prefetch failures are retried explicitly when the user navigates to the page.
                }
            }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            archiveReader?.close()
        } catch (_: Throwable) {
        }
        archiveReader = null
        try {
            epubReader?.close()
        } catch (_: Throwable) {
        }
        epubReader = null
        if (cacheMutex.tryLock()) {
            try {
                bitmapCache.clear()
            } finally {
                cacheMutex.unlock()
            }
        }
    }

    private suspend fun loadLocalPages(format: Format): List<ReaderPage> {
        return when (format) {
            is Format.Directory -> {
                format.file.listFiles()
                    .filter { !it.isDirectory && isSupportedImageName(it.name) }
                    .sortedWith { a, b ->
                        a.name.orEmpty().compareToCaseInsensitiveNaturalOrder(b.name.orEmpty())
                    }
                    .mapIndexed { index, file ->
                        ReaderPage(
                            index = index,
                            label = file.name ?: "Página ${index + 1}",
                            localFile = file,
                        )
                    }
            }

            is Format.Archive -> {
                val reader = format.file.archiveReader()
                archiveMutex.withLock {
                    try {
                        archiveReader?.close()
                    } catch (_: Throwable) {
                    }
                    archiveReader = reader
                    reader.useEntries { entries ->
                        entries
                            .filter { it.isFile && isSupportedImageName(it.name) }
                            .sortedWith { a, b -> a.name.compareToCaseInsensitiveNaturalOrder(b.name) }
                            .mapIndexed { index, entry ->
                                ReaderPage(
                                    index = index,
                                    label = entry.name,
                                    localEntryName = entry.name,
                                )
                            }
                            .toList()
                    }
                }
            }

            is Format.Epub -> {
                val reader = format.file.epubReader()
                archiveMutex.withLock {
                    try {
                        epubReader?.close()
                    } catch (_: Throwable) {
                    }
                    epubReader = reader
                    reader.getImagesFromPages().mapIndexed { index, entryName ->
                        ReaderPage(
                            index = index,
                            label = entryName,
                            localEntryName = entryName,
                        )
                    }
                }
            }
        }
    }

    private suspend fun loadPageBytes(page: ReaderPage): ByteArray {
        page.localFile?.let { file ->
            return file.openSource().buffer().use { it.readByteArray() }
        }

        page.localEntryName?.let { entryName ->
            return archiveMutex.withLock {
                val stream = archiveReader?.getInputStream(entryName)
                    ?: epubReader?.getInputStream(entryName)
                    ?: throw IllegalStateException("Entrada de imagem não encontrada no arquivo: $entryName")
                stream.use { it.readBytes() }
            }
        }

        val remotePage = page.remotePage
            ?: throw IllegalStateException("Página ${page.index + 1} sem origem configurada.")
        val httpSource = onlineSource as? HttpSource
            ?: throw IllegalStateException("A fonte atual não suporta download de páginas HTTP.")

        if (remotePage.imageUrl.isNullOrBlank()) {
            remotePage.imageUrl = httpSource.getImageUrl(remotePage)
        }
        return httpSource.getImage(remotePage).use { response ->
            response.body.bytes()
        }
    }

    companion object {
        const val DEFAULT_MAX_CACHED_PAGES = 12
        const val DEFAULT_PREFETCH_LOOKAHEAD = 2

        private val IMAGE_EXTENSIONS = setOf(
            "jpg",
            "jpeg",
            "png",
            "webp",
            "gif",
            "bmp",
            "avif",
            "heic",
            "heif",
        )

        internal fun isSupportedImageName(name: String?): Boolean {
            if (name.isNullOrBlank()) return false
            val normalized = name.replace('\\', '/')
            val fileName = normalized.substringAfterLast('/')
            if (normalized.startsWith("__MACOSX/") || fileName.startsWith('.')) {
                return false
            }
            val extension = fileName.substringAfterLast('.', "").lowercase()
            return extension in IMAGE_EXTENSIONS
        }
    }
}
