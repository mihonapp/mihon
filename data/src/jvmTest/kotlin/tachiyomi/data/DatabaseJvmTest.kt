package tachiyomi.data

import app.cash.sqldelight.db.SqlDriver
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import mihon.data.database.DatabaseRepositoryImpl
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.data.category.CategoryRepositoryImpl
import tachiyomi.data.chapter.ChapterRepositoryImpl
import tachiyomi.data.history.HistoryRepositoryImpl
import tachiyomi.data.manga.MangaRepositoryImpl
import tachiyomi.domain.category.model.NewCategory
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.history.model.HistoryUpdate
import tachiyomi.domain.manga.model.Manga
import java.nio.file.Path
import kotlin.time.Instant

class DatabaseJvmTest {

    @TempDir
    lateinit var tempDir: Path

    private fun openTestDatabase(fileName: String = "tachiyomi.db"): Pair<SqlDriver, Database> {
        val dbPath = tempDir.resolve(fileName).toAbsolutePath().toString()
        lateinit var driver: SqlDriver
        val databaseRepository = DatabaseRepositoryImpl(lazy { driver })
        driver = createJvmSqlDriver(dbPath, databaseRepository)
        val database = DatabaseBindings.providesDatabase(driver)
        return driver to database
    }

    @Test
    fun `inserts and queries manga, category, chapters, and history on JVM SQLite`() = runTest {
        val (driver, database) = openTestDatabase("crud.db")
        try {
            val mangaRepository = MangaRepositoryImpl(database)
            val categoryRepository = CategoryRepositoryImpl(database)
            val chapterRepository = ChapterRepositoryImpl(database)
            val historyRepository = HistoryRepositoryImpl(database)

            categoryRepository.insert(NewCategory(name = "Action", flags = 0L))
            val categories = categoryRepository.getAll()
            val actionCategory = categories.firstOrNull { it.name == "Action" }
            actionCategory.shouldNotBeNull()

            val insertedManga = mangaRepository.insertNetworkManga(
                listOf(
                    Manga.create().copy(
                        source = 1L,
                        url = "/manga/one-piece",
                        title = "One Piece",
                        author = "Eiichiro Oda",
                        genre = listOf("Action", "Adventure"),
                        favoriteAt = Instant.fromEpochMilliseconds(1_700_000_000_000L),
                    ),
                ),
            ).single()

            mangaRepository.setMangaCategories(insertedManga.id, listOf(actionCategory.id))

            val fetchedManga = mangaRepository.getMangaById(insertedManga.id)
            fetchedManga.title shouldBe "One Piece"
            fetchedManga.author shouldBe "Eiichiro Oda"
            fetchedManga.genre shouldBe listOf("Action", "Adventure")

            val mangaCategories = categoryRepository.getCategoriesByMangaId(insertedManga.id)
            mangaCategories shouldHaveSize 1
            mangaCategories.single().name shouldBe "Action"

            val insertedChapters = chapterRepository.updateFromRemote(
                removedIds = emptyList(),
                added = listOf(
                    Chapter.create().copy(
                        mangaId = insertedManga.id,
                        url = "/chapter/1",
                        name = "Chapter 1",
                        chapterNumber = 1.0,
                        dateFetch = Instant.fromEpochMilliseconds(1_700_000_100_000L),
                    ),
                    Chapter.create().copy(
                        mangaId = insertedManga.id,
                        url = "/chapter/2",
                        name = "Chapter 2",
                        chapterNumber = 2.0,
                        dateFetch = Instant.fromEpochMilliseconds(1_700_000_200_000L),
                    ),
                ),
                updated = emptyList(),
            )
            insertedChapters shouldHaveSize 2

            val readAt = Instant.fromEpochMilliseconds(1_700_000_300_000L)
            historyRepository.upsertHistory(
                HistoryUpdate(
                    chapterId = insertedChapters.first().id,
                    readAt = readAt,
                    sessionReadDuration = 12_500L,
                ),
            )

            val history = historyRepository.getHistoryByMangaId(insertedManga.id)
            history shouldHaveSize 1
            history.single().chapterId shouldBe insertedChapters.first().id
            history.single().readAt shouldBe readAt
            history.single().readDuration shouldBe 12_500L
        } finally {
            driver.close()
        }
    }

    @Test
    fun `handles concurrent IO reads and writes under WAL and busy_timeout without SQLITE_BUSY`() = runTest {
        val (driver, database) = openTestDatabase("concurrency.db")
        try {
            val mangaRepository = MangaRepositoryImpl(database)

            coroutineScope {
                val writers = (1..20).map { index ->
                    async(Dispatchers.IO) {
                        mangaRepository.insertNetworkManga(
                            listOf(
                                Manga.create().copy(
                                    source = 42L,
                                    url = "/manga/concurrent-$index",
                                    title = "Concurrent Manga $index",
                                    favoriteAt = Instant.fromEpochMilliseconds(1_700_000_000_000L + index),
                                ),
                            ),
                        )
                    }
                }
                val readers = (1..20).map {
                    async(Dispatchers.IO) {
                        mangaRepository.getFavorites()
                    }
                }
                writers.awaitAll()
                readers.awaitAll()
            }

            mangaRepository.getFavorites() shouldHaveSize 20
        } finally {
            driver.close()
        }
    }
}
