package mihon.core.archive

import okio.FileSystem
import tachiyomi.core.common.storage.JvmPlatformFile
import tachiyomi.core.common.storage.PlatformFile
import java.io.InputStream
import java.util.zip.ZipFile

class JvmArchiveReader(private val zipFile: ZipFile) : ArchiveReader {

    override fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T {
        val entries = zipFile.entries().asSequence().map { entry ->
            ArchiveEntry(
                name = entry.name,
                isFile = !entry.isDirectory,
            )
        }
        return block(entries)
    }

    override fun getInputStream(entryName: String): InputStream? {
        val entry = zipFile.getEntry(entryName) ?: return null
        return zipFile.getInputStream(entry)
    }

    override fun close() {
        zipFile.close()
    }
}

actual fun PlatformFile.archiveReader(): ArchiveReader {
    val jvmFile = this as? JvmPlatformFile
        ?: error("Expected JvmPlatformFile, got ${this::class.simpleName}")
    check(jvmFile.fileSystem === FileSystem.SYSTEM) {
        "JvmArchiveReader requires FileSystem.SYSTEM"
    }
    return JvmArchiveReader(ZipFile(jvmFile.path.toFile(), Charsets.UTF_8))
}
