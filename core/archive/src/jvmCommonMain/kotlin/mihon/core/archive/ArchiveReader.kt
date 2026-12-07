package mihon.core.archive

import tachiyomi.core.common.storage.PlatformFile
import java.io.Closeable
import java.io.InputStream

interface ArchiveReader : Closeable {
    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T
    fun getInputStream(entryName: String): InputStream?
}

expect fun PlatformFile.archiveReader(): ArchiveReader

fun PlatformFile.epubReader(): EpubReader = EpubReader(archiveReader())
