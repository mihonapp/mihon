package tachiyomi.source.local.io

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.storage.PlatformFile
import tachiyomi.domain.storage.service.StorageManager

@Inject
@SingleIn(AppScope::class)
class LocalSourceFileSystem(
    private val storageManager: StorageManager,
) {

    fun getBaseDirectory(): PlatformFile? {
        return storageManager.getLocalSourceDirectory()
    }

    fun getFilesInBaseDirectory(): List<PlatformFile> {
        return getBaseDirectory()?.listFiles().orEmpty()
    }

    fun getMangaDirectory(name: String): PlatformFile? {
        return getBaseDirectory()
            ?.findFile(name)
            ?.takeIf { it.isDirectory }
    }

    fun getFilesInMangaDirectory(name: String): List<PlatformFile> {
        return getMangaDirectory(name)?.listFiles().orEmpty()
    }
}
