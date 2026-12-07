package mihon.desktop.ui.reader

import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import mihon.core.archive.zipWriter
import mihon.desktop.DesktopAppContainer
import mihon.desktop.DesktopPaths
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.storage.JvmPlatformFile
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalSource
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.time.Instant

class ReaderLoaderAndProgressTest {

    @Test
    fun `loads local cbz pages in natural order, decodes bitmaps, persists progress, and exports to tachibk`(
        @TempDir tempDir: File,
    ) = runTest {
        val dataDir = File(tempDir, "app-data")
        val cacheDir = File(tempDir, "app-cache")
        val container = DesktopAppContainer(DesktopPaths(dataDir = dataDir, cacheDir = cacheDir))

        try {
            // Prepare 3 real PNG images with non-lexicographic names to verify natural sorting.
            val stagingDir = File(tempDir, "staging").apply { val _ = mkdirs() }
            val imageSpecs = listOf(
                Triple("10.png", 32, Color.BLUE),
                Triple("2.png", 24, Color.GREEN),
                Triple("1.png", 16, Color.RED),
            )
            val stagedFiles = imageSpecs.map { (name, size, color) ->
                val file = File(stagingDir, name)
                writeSolidPng(file = file, width = size, height = size, color = color)
                JvmPlatformFile(file.toOkioPath())
            }

            // Package into storage/local/Test Manga/Ch 01.cbz via ZipWriter.
            val mangaDir = File(container.paths.storageDir, "local/Test Manga").apply { val _ = mkdirs() }
            val cbzFile = File(mangaDir, "Ch 01.cbz")
            val cbzPlatformFile = JvmPlatformFile(cbzFile.toOkioPath())
            cbzPlatformFile.zipWriter().use { writer ->
                stagedFiles.forEach { writer.write(it) }
            }

            // Insert favorite local manga + chapter into SQLite.
            val manga = container.mangaRepository.insertNetworkManga(
                listOf(
                    Manga.create().copy(
                        source = LocalSource.ID,
                        url = "Test Manga",
                        title = "Test Manga",
                        favoriteAt = Instant.fromEpochMilliseconds(1_700_000_000_000L),
                    ),
                ),
            ).single()

            val chapter = container.chapterRepository.updateFromRemote(
                removedIds = emptyList(),
                added = listOf(
                    Chapter.create().copy(
                        mangaId = manga.id,
                        url = "Test Manga/Ch 01.cbz",
                        name = "Ch 01",
                        chapterNumber = 1.0,
                        dateFetch = Instant.fromEpochMilliseconds(1_700_000_100_000L),
                    ),
                ),
                updated = emptyList(),
            ).single()

            // Load pages via ReaderPageLoader and verify natural sort + decoding.
            ReaderPageLoader(container = container, manga = manga, chapter = chapter).use { loader ->
                val pageList = loader.loadPageList()
                pageList shouldHaveSize 3
                pageList.map { it.label } shouldContainExactly listOf("1.png", "2.png", "10.png")

                val expectedWidths = listOf(16, 24, 32)
                for (index in 0..2) {
                    val bitmap = loader.loadPageBitmap(index)
                    bitmap.width shouldBe expectedWidths[index]
                    bitmap.height shouldBeGreaterThan 0
                }
            }

            // Track progress to the last page (index 2 of 3) via ReaderProgressTracker.
            val tracker = ReaderProgressTracker(
                container = container,
                mangaId = manga.id,
                chapterId = chapter.id,
            )
            val context = tracker.loadContext()
            context.manga.id shouldBe manga.id
            context.chapter.id shouldBe chapter.id

            tracker.onPageChanged(pageIndex = 2, totalPages = 3)

            // Verify SQLite chapter and history tables were updated.
            val updatedChapter = container.chapterRepository.getChapterById(chapter.id).shouldNotBeNull()
            updatedChapter.read.shouldBeTrue()
            updatedChapter.lastPageRead shouldBe 2

            val historyEntries = container.getHistory.subscribe("").first()
            historyEntries shouldHaveSize 1
            historyEntries.single().chapterId shouldBe chapter.id

            // Export .tachibk and verify read progress is present in the decoded backup.
            val backupFile = JvmPlatformFile(File(tempDir, "reader-progress.tachibk").toOkioPath())
            backupFile.openSink().close()
            val _ = container.backupCreator.backup(backupFile, BackupOptions())

            val decodedManga = container.backupDecoder.decodeEntries(backupFile).toList()
            decodedManga shouldHaveSize 1
            val backupChapter = decodedManga.single().chapters.single()
            backupChapter.read.shouldBeTrue()
            backupChapter.lastPageRead shouldBe 2L
        } finally {
            container.close()
        }
    }

    private fun writeSolidPng(file: File, width: Int, height: Int, color: Color) {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = image.createGraphics()
        try {
            graphics.color = color
            graphics.fillRect(0, 0, width, height)
        } finally {
            graphics.dispose()
        }
        val written = ImageIO.write(image, "png", file)
        written.shouldBeTrue()
    }
}
