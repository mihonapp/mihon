package tachiyomi.domain.storage.service

import eu.kanade.tachiyomi.util.storage.DiskUtil
import tachiyomi.core.common.storage.AndroidPlatformFile
import tachiyomi.core.common.storage.PlatformFile

internal actual fun createNoMediaFile(directory: PlatformFile) {
    val androidFile = directory as? AndroidPlatformFile ?: return
    DiskUtil.createNoMediaFile(androidFile.uniFile, androidFile.context)
}
