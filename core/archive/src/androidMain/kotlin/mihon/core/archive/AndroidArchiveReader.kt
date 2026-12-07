package mihon.core.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import me.zhanghai.android.libarchive.ArchiveException
import tachiyomi.core.common.storage.AndroidPlatformFile
import tachiyomi.core.common.storage.PlatformFile
import java.io.InputStream

class AndroidArchiveReader(pfd: ParcelFileDescriptor) : ArchiveReader {
    private val size = pfd.statSize
    private val address = Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, pfd.fileDescriptor, 0)

    override fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T = ArchiveInputStream(address, size).use {
        block(generateSequence { it.getNextEntry() })
    }

    override fun getInputStream(entryName: String): InputStream? {
        val archive = ArchiveInputStream(address, size)
        try {
            while (true) {
                val entry = archive.getNextEntry() ?: break
                if (entry.name == entryName) {
                    return archive
                }
            }
        } catch (e: ArchiveException) {
            archive.close()
            throw e
        }
        archive.close()
        return null
    }

    override fun close() {
        Os.munmap(address, size)
    }
}

fun ArchiveReader(pfd: ParcelFileDescriptor): ArchiveReader = AndroidArchiveReader(pfd)

actual fun PlatformFile.archiveReader(): ArchiveReader {
    val androidFile = this as? AndroidPlatformFile
        ?: error("Expected AndroidPlatformFile, got ${this::class.simpleName}")
    return androidFile.uniFile.archiveReader(androidFile.context)
}
