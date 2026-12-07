package mihon.desktop

import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.storage.JvmPlatformFile
import tachiyomi.domain.category.model.NewCategory
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalSource
import java.io.File
import kotlin.time.Instant

class DesktopAppContainerTest {

    @Test
    fun `initializes services, creates storage directories, registers LocalSource, and round-trips backup`(
        @TempDir tempDir: File,
    ) = runTest {
        val dataDir = File(tempDir, "app-data")
        val cacheDir = File(tempDir, "app-cache")
        val container = DesktopAppContainer(DesktopPaths(dataDir = dataDir, cacheDir = cacheDir))

        try {
            // StorageManager initializes required subdirectories
            container.storageManager.getLocalSourceDirectory().shouldNotBeNull().exists().shouldBeTrue()
            container.storageManager.getAutomaticBackupsDirectory().shouldNotBeNull().exists().shouldBeTrue()
            container.storageManager.getDownloadsDirectory().shouldNotBeNull().exists().shouldBeTrue()

            // LocalSource is registered in JvmSourceManager
            container.sourceManager.get(LocalSource.ID) shouldBe container.localSource
            container.sourceManager.getAll().any { it.id == LocalSource.ID }.shouldBeTrue()

            // Database opens cleanly and supports CRUD
            container.categoryRepository.insert(NewCategory(name = "Desktop Test", flags = 0L))
            val category = container.getCategories.await().firstOrNull { it.name == "Desktop Test" }
            category.shouldNotBeNull()

            val manga = container.mangaRepository.insertNetworkManga(
                listOf(
                    Manga.create().copy(
                        source = LocalSource.ID,
                        url = "sample-manga",
                        title = "Sample Desktop Manga",
                        favoriteAt = Instant.fromEpochMilliseconds(1_700_000_000_000L),
                    ),
                ),
            ).single()
            container.mangaRepository.setMangaCategories(manga.id, listOf(category.id))

            val insertedChapters = container.chapterRepository.updateFromRemote(
                removedIds = emptyList(),
                added = listOf(
                    Chapter.create().copy(
                        mangaId = manga.id,
                        url = "sample-manga/ch1.cbz",
                        name = "Chapter 1",
                        chapterNumber = 1.0,
                        dateFetch = Instant.fromEpochMilliseconds(1_700_000_100_000L),
                    ),
                ),
                updated = emptyList(),
            )
            insertedChapters shouldHaveSize 1

            // BackupCreator creates a valid .tachibk file
            val backupFile = JvmPlatformFile(File(tempDir, "desktop-backup.tachibk").toOkioPath())
            backupFile.openSink().close()
            val backupUri = container.backupCreator.backup(backupFile, BackupOptions())
            backupUri.shouldNotBeBlank()
            File(tempDir, "desktop-backup.tachibk").length().let { it > 0L }.shouldBeTrue()

            // BackupRestorer restores it cleanly into a fresh container
            val restoreDataDir = File(tempDir, "restore-data")
            val restoreCacheDir = File(tempDir, "restore-cache")
            DesktopAppContainer(DesktopPaths(dataDir = restoreDataDir, cacheDir = restoreCacheDir)).use { restored ->
                restored.backupRestorer.restore(backupFile, RestoreOptions())

                val favorites = restored.getFavorites.await()
                favorites shouldHaveSize 1
                favorites.single().title shouldBe "Sample Desktop Manga"

                val chapters = restored.getChaptersByMangaId.await(favorites.single().id)
                chapters shouldHaveSize 1
                chapters.single().name shouldBe "Chapter 1"
            }
        } finally {
            container.close()
        }
    }
}
