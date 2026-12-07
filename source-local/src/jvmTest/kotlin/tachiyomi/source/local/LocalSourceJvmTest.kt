package tachiyomi.source.local

import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mihon.core.archive.archiveReader
import mihon.core.archive.zipWriter
import nl.adaptivity.xmlutil.serialization.XML
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.JvmPreferenceStore
import tachiyomi.core.common.storage.FolderProvider
import tachiyomi.core.common.storage.JvmPlatformFile
import tachiyomi.core.common.storage.JvmPlatformFileFactory
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.io.Format
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.File

class LocalSourceJvmTest {

    @Test
    fun `lists unicode manga, parses ComicInfo metadata, lists chapter and extracts pages on Windows paths`(
        @TempDir tempDir: File,
    ) = runTest {
        val baseDir = File(tempDir, "storage").apply { mkdirs() }
        val prefsFile = File(tempDir, "prefs.json").toOkioPath()

        val storagePreferences = StoragePreferences(
            folderProvider = object : FolderProvider {
                override fun directory(): File = baseDir
                override fun path(): String = baseDir.absolutePath
            },
            preferenceStore = JvmPreferenceStore(prefsFile),
        )
        val storageManager = StorageManager(
            scope = backgroundScope,
            fileFactory = JvmPlatformFileFactory(),
            storagePreferences = storagePreferences,
        )
        val fileSystem = LocalSourceFileSystem(storageManager)
        val coverManager = LocalCoverManager(fileSystem)
        val json = Json { ignoreUnknownKeys = true }
        val xml = XML.v1 {
            defaultPolicy {
                ignoreUnknownChildren()
            }
        }
        val localSource = LocalSource(
            stringProvider = JvmLocalSourceStringProvider(),
            fileSystem = fileSystem,
            coverManager = coverManager,
            json = json,
            xml = xml,
        )

        val localRoot = storageManager.getLocalSourceDirectory().shouldNotBeNull()
        val mangaFolderName = "Mangá Teste (ação)"
        val mangaDir = localRoot.createDirectory(mangaFolderName).shouldNotBeNull()

        val stagingDir = File(tempDir, "staging").apply { mkdirs() }
        val comicInfoContent = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
                <Title>Capítulo Um</Title>
                <Series>Série Especial Ação</Series>
                <Number>1</Number>
                <Summary>Resumo com acentuação: coração e ação.</Summary>
                <Writer>Autor Brasileiro</Writer>
                <Penciller>Artista Ilustrador</Penciller>
            </ComicInfo>
        """.trimIndent()
        val comicInfoStaging = File(stagingDir, "ComicInfo.xml").apply {
            writeText(comicInfoContent, Charsets.UTF_8)
        }
        val page1Bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x01, 0x02)
        val page2Bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x03, 0x04)
        val page2Staging = File(stagingDir, "002.jpg").apply { writeBytes(page2Bytes) }
        val page1Staging = File(stagingDir, "001.jpg").apply { writeBytes(page1Bytes) }

        val chapterArchive = mangaDir.createFile("Cap 01 - Início.cbz").shouldNotBeNull()
        chapterArchive.zipWriter().use { writer ->
            writer.write(JvmPlatformFile(comicInfoStaging.toOkioPath()))
            writer.write(JvmPlatformFile(page2Staging.toOkioPath()))
            writer.write(JvmPlatformFile(page1Staging.toOkioPath()))
        }

        // Verify LocalSource lists the manga
        val mangasPage = localSource.getPopularManga(1)
        mangasPage.mangas shouldHaveSize 1
        val listedManga = mangasPage.mangas.single()
        listedManga.title shouldBe mangaFolderName
        listedManga.url shouldBe mangaFolderName

        // Verify LocalSource reads ComicInfo.xml metadata and lists the chapter
        val update = localSource.getMangaUpdate(
            manga = listedManga,
            chapters = emptyList(),
            fetchDetails = true,
            fetchChapters = true,
        )
        update.manga.title shouldBe "Série Especial Ação"
        update.manga.author shouldBe "Autor Brasileiro"
        update.manga.artist shouldBe "Artista Ilustrador"
        update.manga.description shouldBe "Resumo com acentuação: coração e ação."

        update.chapters shouldHaveSize 1
        val chapter = update.chapters.single()
        chapter.url shouldBe "$mangaFolderName/Cap 01 - Início.cbz"
        chapter.name shouldBe "Capítulo Um"
        chapter.chapter_number shouldBe 1f

        // Verify Format and reading/extracting pages in natural order
        val format = localSource.getFormat(chapter).shouldBeInstanceOf<Format.Archive>()
        format.file.archiveReader().use { reader ->
            val imageEntries = reader.useEntries { entries ->
                entries
                    .filter { it.isFile && it.name.endsWith(".jpg", ignoreCase = true) }
                    .sortedWith { a, b -> a.name.compareToCaseInsensitiveNaturalOrder(b.name) }
                    .toList()
            }
            imageEntries.map { it.name } shouldBe listOf("001.jpg", "002.jpg")
            reader.getInputStream("001.jpg").shouldNotBeNull().use { it.readBytes() } shouldBe page1Bytes
            reader.getInputStream("002.jpg").shouldNotBeNull().use { it.readBytes() } shouldBe page2Bytes
        }
    }
}
