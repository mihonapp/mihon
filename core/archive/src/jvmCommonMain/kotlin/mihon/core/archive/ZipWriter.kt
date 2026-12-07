package mihon.core.archive

import tachiyomi.core.common.storage.PlatformFile
import java.io.Closeable

interface ZipWriter : Closeable {
    fun write(file: PlatformFile)
}

expect fun PlatformFile.zipWriter(): ZipWriter
