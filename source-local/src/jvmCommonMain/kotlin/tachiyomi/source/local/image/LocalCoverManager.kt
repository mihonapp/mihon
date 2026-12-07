package tachiyomi.source.local.image

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.source.model.SManga
import okio.buffer
import tachiyomi.core.common.storage.PlatformFile
import tachiyomi.core.common.storage.nameWithoutExtension
import tachiyomi.source.local.createNoMediaFile
import tachiyomi.source.local.io.LocalSourceFileSystem
import tachiyomi.source.local.isImage
import java.io.InputStream

private const val DEFAULT_COVER_NAME = "cover.jpg"

@Inject
@SingleIn(AppScope::class)
class LocalCoverManager(
    private val fileSystem: LocalSourceFileSystem,
) {

    fun find(mangaUrl: String): PlatformFile? {
        return fileSystem.getFilesInMangaDirectory(mangaUrl)
            // Get all file whose names start with "cover"
            .filter { it.isFile && it.nameWithoutExtension.equals("cover", ignoreCase = true) }
            // Get the first actual image
            .firstOrNull { isImage(it.name) { it.openSource().buffer().inputStream() } }
    }

    @IgnorableReturnValue
    fun update(
        manga: SManga,
        inputStream: InputStream,
    ): PlatformFile? {
        val directory = fileSystem.getMangaDirectory(manga.url)
        if (directory == null) {
            inputStream.close()
            return null
        }

        val targetFile = find(manga.url) ?: directory.createFile(DEFAULT_COVER_NAME)!!

        inputStream.use { input ->
            targetFile.openSink().buffer().outputStream().use { output ->
                input.copyTo(output)
            }
        }

        createNoMediaFile(directory)

        manga.thumbnail_url = targetFile.uriString
        return targetFile
    }
}
