package mihon.core.archive

import okio.buffer
import tachiyomi.core.common.storage.PlatformFile
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class JvmZipWriter(file: PlatformFile) : ZipWriter {
    private val zipOutputStream = ZipOutputStream(
        BufferedOutputStream(file.openSink().buffer().outputStream()),
        Charsets.UTF_8,
    )

    override fun write(file: PlatformFile) {
        val entryName = file.name ?: error("Cannot write unnamed file to zip")
        zipOutputStream.putNextEntry(ZipEntry(entryName))
        file.openSource().buffer().inputStream().use { input ->
            input.copyTo(zipOutputStream)
        }
        zipOutputStream.closeEntry()
    }

    override fun close() {
        zipOutputStream.close()
    }
}

actual fun PlatformFile.zipWriter(): ZipWriter = JvmZipWriter(this)
