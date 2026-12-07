package tachiyomi.domain.storage.service

import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.JvmPreferenceStore
import tachiyomi.core.common.storage.FolderProvider
import tachiyomi.core.common.storage.JvmPlatformFileFactory
import java.io.File

class StorageManagerJvmTest {

    @Test
    fun `creates autobackup, downloads, and local directories when base storage changes`(@TempDir tempDir: File) =
        runTest(UnconfinedTestDispatcher()) {
            val initialDir = File(tempDir, "initial").apply { mkdirs() }
            val updatedDir = File(tempDir, "updated").apply { mkdirs() }
            val prefsFile = File(tempDir, "prefs.json").toOkioPath()

            val preferenceStore = JvmPreferenceStore(prefsFile)
            val storagePreferences = StoragePreferences(
                folderProvider = object : FolderProvider {
                    override fun directory(): File = initialDir
                    override fun path(): String = initialDir.toURI().toString()
                },
                preferenceStore = preferenceStore,
            )

            val storageManager = StorageManager(
                scope = backgroundScope,
                fileFactory = JvmPlatformFileFactory(),
                storagePreferences = storagePreferences,
            )
            advanceUntilIdle()

            storagePreferences.baseStorageDirectory.set(updatedDir.toURI().toString())
            advanceUntilIdle()

            File(updatedDir, "autobackup").isDirectory shouldBe true
            File(updatedDir, "downloads").isDirectory shouldBe true
            File(updatedDir, "local").isDirectory shouldBe true

            storageManager.changes.first()

            val backups = storageManager.getAutomaticBackupsDirectory().shouldNotBeNull()
            val downloads = storageManager.getDownloadsDirectory().shouldNotBeNull()
            val local = storageManager.getLocalSourceDirectory().shouldNotBeNull()

            backups.name shouldBe "autobackup"
            backups.isDirectory shouldBe true
            downloads.name shouldBe "downloads"
            downloads.isDirectory shouldBe true
            local.name shouldBe "local"
            local.isDirectory shouldBe true
        }

    @Test
    fun `invalidates cache and recreates local directory after external deletion`(@TempDir tempDir: File) = runTest {
        val baseDir = File(tempDir, "storage").apply { mkdirs() }
        val prefsFile = File(tempDir, "prefs.json").toOkioPath()

        val preferenceStore = JvmPreferenceStore(prefsFile)
        val storagePreferences = StoragePreferences(
            folderProvider = object : FolderProvider {
                override fun directory(): File = baseDir
                override fun path(): String = baseDir.toURI().toString()
            },
            preferenceStore = preferenceStore,
        )

        val storageManager = StorageManager(
            scope = backgroundScope,
            fileFactory = JvmPlatformFileFactory(),
            storagePreferences = storagePreferences,
        )

        val firstLocal = storageManager.getLocalSourceDirectory().shouldNotBeNull()
        firstLocal.exists() shouldBe true
        val localFile = File(baseDir, "local")
        localFile.isDirectory shouldBe true

        // Delete the cached directory externally from disk
        localFile.deleteRecursively() shouldBe true
        firstLocal.exists() shouldBe false

        // Subsequent call must detect !exists(), invalidate cache, and recreate without throwing
        val recreatedLocal = storageManager.getLocalSourceDirectory().shouldNotBeNull()
        recreatedLocal.exists() shouldBe true
        recreatedLocal.isDirectory shouldBe true
        localFile.isDirectory shouldBe true
    }
}
