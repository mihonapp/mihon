package eu.kanade.tachiyomi.data.download

import android.content.Context
import android.os.ParcelFileDescriptor
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.Downloader.Companion.TMP_DIR_SUFFIX
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mihon.core.archive.ZipWriter
import okio.Buffer
import okio.BufferedSource
import okio.buffer
import okio.source
import okio.utf8Size
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.metadata.comicinfo.COMIC_INFO_FILE
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer

internal class CbzMemory(private val limit: () -> Long, private val limitMessage: () -> String) {
    private var used = 0L
    private val admission = Mutex()
    private val active = MutableStateFlow(0)

    suspend fun download(block: suspend (oneAtATime: Boolean) -> Unit) {
        admission.withLock { active.update { it + 1 } }
        try {
            block(false)
            return
        } catch (_: CbzLimitException) {
            // Retry after the other archives and their in-flight pages have released their memory.
        } finally {
            active.update { it - 1 }
        }
        admission.withLock {
            active.first { it == 0 }
            block(true)
        }
    }

    @Synchronized
    fun reserve(bytes: Long) {
        if (bytes > limit() - used) throw CbzLimitException(limitMessage())
        used += bytes
    }

    @Synchronized
    fun release(bytes: Long) {
        used -= bytes
    }
}

internal open class CbzWriteException(message: String?, cause: Throwable? = null) : IOException(message, cause)

private class CbzLimitException(message: String) : CbzWriteException(message)

private class ChapterBuffer(private val memory: CbzMemory) : Closeable {
    val data = Buffer()
    private var reserved = 0L

    fun reserve(size: Long) {
        // Account for whole segments, including the unused end of the last one.
        val capacity = (size + BLOCK_SIZE - 1) / BLOCK_SIZE * BLOCK_SIZE
        if (capacity > reserved) {
            memory.reserve(capacity - reserved)
            reserved = capacity
        }
    }

    fun read(input: InputStream) {
        val source = input.source()
        do {
            reserve(data.size + BLOCK_SIZE)
        } while (source.read(data, BLOCK_SIZE) != -1L)
    }

    override fun close() {
        data.clear()
        memory.release(reserved)
        reserved = 0
    }

    private companion object {
        const val BLOCK_SIZE = 8192L
    }
}

internal class MemoryChapter(private val context: Context, private val memory: CbzMemory) : Closeable {
    private val archive = ChapterBuffer(memory)
    private val pages = mutableMapOf<String, String>()
    private var writer: ZipWriter? = null
    private var discarded = false
    private var writerBytes = 0L
    private var limitFailure: CbzLimitException? = null

    @Synchronized
    fun hasPage(prefix: String) = prefix in pages

    fun addPage(prefix: String, input: InputStream, mime: String?) {
        ChapterBuffer(memory).use { page ->
            page.read(input)
            check(page.data.size > 0) { "Empty page: $prefix" }
            val extension = ImageUtil.getExtensionFromMimeType(mime) {
                // The decoder may buffer the input while identifying an image without a matching MIME type.
                page.reserve(page.data.size * 2)
                page.data.clone().inputStream()
            }
            val name = "$prefix.$extension"
            synchronized(this) {
                check(prefix !in pages)
                write(name, page.data)
                pages[prefix] = name
            }
        }
    }

    private fun append(block: ByteBuffer) {
        if (discarded) {
            block.position(block.limit())
            return
        }
        try {
            archive.reserve(archive.data.size + block.remaining())
        } catch (e: CbzLimitException) {
            // The JNI callback converts this exception to ArchiveException on its way back to Kotlin.
            limitFailure = e
            throw e
        }
        archive.data.write(block)
    }

    private fun write(name: String, data: Buffer) {
        // Leave room for the native writer's blocks and its central directory entry for each page.
        val overhead = if (writer == null) 32 * 1024L + 1024 else 1024L
        memory.reserve(overhead)
        writerBytes += overhead
        try {
            val zip = writer ?: ZipWriter(context, ::append).also { writer = it }
            zip.write(name, data.size, data)
        } catch (e: Exception) {
            throw limitFailure ?: CbzWriteException(e.message, e)
        }
    }

    suspend fun save(dir: UniFile, chapterDirname: String, pageCount: Int, comicInfo: String) {
        check(pages.size == pageCount)
        writer?.let { zip ->
            ChapterBuffer(memory).use { metadata ->
                metadata.reserve(comicInfo.utf8Size())
                metadata.data.writeUtf8(comicInfo)
                write(COMIC_INFO_FILE, metadata.data)
            }
            writer = null
            try {
                zip.close()
            } catch (e: IOException) {
                throw limitFailure ?: e
            }
        }
        currentCoroutineContext().ensureActive()
        val finalName = "$chapterDirname.cbz"
        val tmpName = "$chapterDirname.cbz$TMP_DIR_SUFFIX"
        val tmp = checkNotNull(dir.createFile(tmpName)) { "Failed to create $tmpName" }
        if (tmp.name != tmpName) {
            tmp.delete()
            error("Failed to create $tmpName")
        }
        tmp.openOutputStream().use { archive.data.copyTo(it) }
        verifyCbz(context, tmp, archive.data.size, pages.values)
        currentCoroutineContext().ensureActive()
        check(dir.findFile(finalName) == null && tmp.renameTo(finalName)) { "Failed to rename CBZ: $finalName" }
        // Some providers choose a new name on collision and still report success.
        if (tmp.name != finalName) {
            tmp.delete()
            error("Failed to rename CBZ: $finalName")
        }
    }

    override fun close() {
        discarded = true
        try {
            writer?.close()
        } catch (_: IOException) {
            // An already failed writer can report the same failure again when freed.
        } finally {
            writer = null
            memory.release(writerBytes)
            writerBytes = 0L
            archive.close()
        }
    }
}

internal fun verifyCbz(context: Context, file: UniFile, size: Long, pages: Collection<String>) {
    val expected = pages.toMutableSet().apply { add(COMIC_INFO_FILE) }
    val fd = checkNotNull(context.contentResolver.openFileDescriptor(file.uri, "r"))
    ParcelFileDescriptor.AutoCloseInputStream(fd).use { input ->
        check(input.channel.size() == size) { "Incomplete CBZ: ${file.name}" }
        fun at(offset: Long): BufferedSource {
            input.channel.position(offset)
            return input.source().buffer()
        }

        // Our writer produces a single disk without an archive comment (ZIP APPNOTE 4.3.12–16).
        var directoryEnd = size - 22
        val end = at(directoryEnd)
        check(end.readIntLe() == 0x06054b50)
        end.skip(6)
        var count = end.readShortLe().toUShort().toLong()
        var length = end.readIntLe().toUInt().toLong()
        var offset = end.readIntLe().toUInt().toLong()
        check(end.readShortLe().toInt() == 0)
        val saturated = count == 0xffffL || length == 0xffffffffL || offset == 0xffffffffL
        val locator = if (saturated) at(size - 42) else null
        if (locator != null && locator.readIntLe() == 0x07064b50) {
            locator.skip(4)
            directoryEnd = locator.readLongLe()
            val zip64 = at(directoryEnd)
            check(zip64.readIntLe() == 0x06064b50)
            zip64.skip(28)
            count = zip64.readLongLe()
            length = zip64.readLongLe()
            offset = zip64.readLongLe()
        }
        check(count == expected.size.toLong()) { "Incorrect CBZ entry count: $count" }
        check(length in 0..directoryEnd && offset == directoryEnd - length)
        val directory = at(offset)
        repeat(expected.size) {
            check(directory.readIntLe() == 0x02014b50)
            directory.skip(24)
            val nameSize = directory.readShortLe().toUShort().toLong()
            val extraSize = directory.readShortLe().toUShort().toLong()
            val commentSize = directory.readShortLe().toUShort().toLong()
            directory.skip(12)
            val name = directory.readUtf8(nameSize)
            check(expected.remove(name)) { "Unexpected CBZ entry: $name" }
            directory.skip(extraSize + commentSize)
            length -= 46 + nameSize + extraSize + commentSize
        }
        check(length == 0L && expected.isEmpty())
    }
}
