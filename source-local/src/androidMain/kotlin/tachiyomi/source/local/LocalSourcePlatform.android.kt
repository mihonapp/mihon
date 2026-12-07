package tachiyomi.source.local

import eu.kanade.tachiyomi.util.storage.DiskUtil
import tachiyomi.core.common.storage.AndroidPlatformFile
import tachiyomi.core.common.storage.PlatformFile
import tachiyomi.core.common.util.system.ImageUtil
import java.io.InputStream

internal actual fun createNoMediaFile(directory: PlatformFile) {
    val androidFile = directory as? AndroidPlatformFile ?: return
    DiskUtil.createNoMediaFile(androidFile.uniFile, androidFile.context)
}

internal actual fun isImage(name: String?, openStream: () -> InputStream): Boolean {
    return ImageUtil.isImage(name, openStream)
}
