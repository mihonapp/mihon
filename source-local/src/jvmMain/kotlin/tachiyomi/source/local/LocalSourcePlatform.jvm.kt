package tachiyomi.source.local

import tachiyomi.core.common.storage.PlatformFile
import java.io.InputStream

private val IMAGE_EXTENSIONS = setOf(
    "avif",
    "gif",
    "heif",
    "jpeg",
    "jpg",
    "jxl",
    "jp2",
    "jpx",
    "png",
    "webp",
)

internal actual fun createNoMediaFile(directory: PlatformFile) = Unit

internal actual fun isImage(name: String?, openStream: () -> InputStream): Boolean {
    if (name == null) return false
    val extension = name.substringAfterLast('.', "").lowercase()
    if (extension in IMAGE_EXTENSIONS) return true

    return try {
        openStream().use { stream ->
            val header = ByteArray(12)
            val read = stream.read(header)
            if (read < 4) return false
            val isJpeg = header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() && header[2] == 0xFF.toByte()
            val isPng = header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
                header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
            val isGif = header[0] == 0x47.toByte() && header[1] == 0x49.toByte() &&
                header[2] == 0x46.toByte() && header[3] == 0x38.toByte()
            val isWebp = read >= 12 &&
                header[0] == 0x52.toByte() && header[1] == 0x49.toByte() &&
                header[2] == 0x46.toByte() && header[3] == 0x46.toByte() &&
                header[8] == 0x57.toByte() && header[9] == 0x45.toByte() &&
                header[10] == 0x42.toByte() && header[11] == 0x50.toByte()
            isJpeg || isPng || isGif || isWebp
        }
    } catch (_: Exception) {
        false
    }
}
