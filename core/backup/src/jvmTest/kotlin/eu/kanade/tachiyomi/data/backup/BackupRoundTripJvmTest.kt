package eu.kanade.tachiyomi.data.backup

import app.cash.sqldelight.db.SqlDriver
import eu.kanade.tachiyomi.data.backup.create.BackupCreator
import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import eu.kanade.tachiyomi.data.backup.create.creators.CategoriesBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.ExtensionStoresBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.MangaBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.PreferenceBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.SourcesBackupCreator
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupHistory
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import eu.kanade.tachiyomi.data.backup.models.BackupPreference
import eu.kanade.tachiyomi.data.backup.models.BackupSource
import eu.kanade.tachiyomi.data.backup.models.BackupSourcePreferences
import eu.kanade.tachiyomi.data.backup.models.BackupTracking
import eu.kanade.tachiyomi.data.backup.models.BooleanPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.FloatPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.IntPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.LongPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.StringPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.StringSetPreferenceValue
import eu.kanade.tachiyomi.data.backup.restore.BackupRestorer
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import eu.kanade.tachiyomi.data.backup.restore.restorers.CategoriesRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.ExtensionStoreRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.MangaRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.PreferenceRestorer
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotBeBlank
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.protobuf.ProtoBuf
import mihon.data.database.DatabaseRepositoryImpl
import mihon.domain.extension.interactor.GetExtensionStores
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.repository.ExtensionStoreRepository
import okio.Buffer
import okio.IOException
import okio.Path.Companion.toOkioPath
import okio.Sink
import okio.buffer
import okio.gzip
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.JvmPreferenceStore
import tachiyomi.core.common.storage.JvmPlatformFile
import tachiyomi.core.common.storage.JvmPlatformFileFactory
import tachiyomi.data.Database
import tachiyomi.data.DatabaseBindings
import tachiyomi.data.backup.RestoreRepositoryImpl
import tachiyomi.data.category.CategoryRepositoryImpl
import tachiyomi.data.chapter.ChapterRepositoryImpl
import tachiyomi.data.createJvmSqlDriver
import tachiyomi.data.history.HistoryRepositoryImpl
import tachiyomi.data.manga.MangaRepositoryImpl
import tachiyomi.data.source.StubSourceRepositoryImpl
import tachiyomi.data.track.TrackRepositoryImpl
import tachiyomi.domain.backup.service.BackupPreferences
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.FetchInterval
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.service.SourceManager
import java.nio.file.Path

class BackupRoundTripJvmTest {

    @TempDir
    lateinit var tempDir: Path

    private val protoBuf = ProtoBuf
    private val stringProvider = JvmBackupStringProvider()
    private val backupDecoder = BackupDecoder(parser = protoBuf, stringProvider = stringProvider)

    @Test
    fun `BackupDecoder decodes valid GZIP, valid plain protobuf, and fails cleanly on corrupted streams`() = runTest {
        val sampleBackup = buildSampleAndroidBackup()
        val rawProtobuf = protoBuf.encodeToByteArray(Backup.serializer(), sampleBackup)
        val gzipBuffer = Buffer()
        (gzipBuffer as Sink).gzip().buffer().use { it.write(rawProtobuf) }
        val gzippedBytes = gzipBuffer.readByteArray()

        // 1. Valid GZIP stream
        val gzipMeta = backupDecoder.decodeMetadata { Buffer().write(gzippedBytes) }
        val gzipEntries = backupDecoder.decodeEntries { Buffer().write(gzippedBytes) }.toList()
        gzipMeta.entryCount shouldBe 1
        gzipMeta.backup.backupCategories.map { it.name } shouldBe listOf("Reading", "Favorites")
        gzipEntries shouldHaveSize 1
        gzipEntries.single().title shouldBe "Vinland Saga"

        // 2. Valid plain (non-gzipped) protobuf stream
        val plainMeta = backupDecoder.decodeMetadata { Buffer().write(rawProtobuf) }
        val plainEntries = backupDecoder.decodeEntries { Buffer().write(rawProtobuf) }.toList()
        plainMeta.entryCount shouldBe 1
        plainMeta.backup.backupSourcePreferences shouldHaveSize 1
        plainEntries shouldHaveSize 1
        plainEntries.single().url shouldBe "/manga/vinland-saga"

        // 3. Corrupted / truncated stream fails with descriptive exception and does not corrupt DB
        val truncatedGzip = gzippedBytes.copyOf(gzippedBytes.size / 2)
        val truncatedError = assertThrows<IOException> {
            val _ = backupDecoder.decodeMetadata { Buffer().write(truncatedGzip) }
        }
        truncatedError.message.shouldNotBeNull().shouldNotBeBlank()

        val garbageError = assertThrows<IOException> {
            val _ = backupDecoder.decodeMetadata { Buffer().write(byteArrayOf(0x0F, 0x00, 0x01)) }
        }
        garbageError.message.shouldNotBeNull().shouldNotBeBlank()

        // Verify restoring a corrupted stream leaves JVM DB completely untouched
        val (driver, database) = openTestDatabase("corrupted.db")
        try {
            val env = createBackupEnvironment(database, "corrupted_prefs")
            assertThrows<IOException> {
                env.backupRestorer.restore(
                    openSource = { Buffer().write(truncatedGzip) },
                    options = RestoreOptions(),
                )
            }
            env.mangaRepository.getFavorites() shouldHaveSize 0
            env.categoryRepository.getAll().filterNot { it.isSystemCategory } shouldHaveSize 0
        } finally {
            driver.close()
        }
    }

    @Test
    fun `Android to PC to Android round-trip preserves reading progress updates and source preferences`() = runTest {
        val (driver, database) = openTestDatabase("roundtrip.db")
        try {
            val env = createBackupEnvironment(database, "roundtrip_prefs")

            // Step 1: Encode an Android .tachibk (GZIP + protobuf) with manga, chapters, history, categories,
            // tracking, AND backupSourcePreferences with multiple value types.
            val androidBackup = buildSampleAndroidBackup()
            val androidBackupFile = JvmPlatformFile(tempDir.resolve("android_input.tachibk").toOkioPath())
            androidBackupFile.openSink().gzip().buffer().use { sink ->
                val writer = BackupWriter(sink, protoBuf)
                androidBackup.backupManga.forEach(writer::writeEntry)
                writer.writeMetadata(androidBackup.copy(backupManga = emptyList()))
            }

            // Step 2: Restore into real JVM SQLite DB + JvmSourcePreferenceStore
            env.backupRestorer.restore(androidBackupFile, RestoreOptions())

            // Verify restored state in JVM SQLite DB
            val restoredManga = env.mangaRepository.getMangaByUrlAndSourceId("/manga/vinland-saga", 987654321L)
            restoredManga.shouldNotBeNull()
            restoredManga.title shouldBe "Vinland Saga"
            restoredManga.favorite shouldBe true

            val restoredChapters = env.chapterRepository.getChapterByMangaId(restoredManga.id)
            restoredChapters shouldHaveSize 2
            val chapter2 = restoredChapters.first { it.url == "/chapter/2" }
            chapter2.read shouldBe false
            chapter2.lastPageRead shouldBe 7

            // Step 3: Simulate user reading progress update on PC (JVM)
            env.chapterRepository.update(
                ChapterUpdate(id = chapter2.id) {
                    read = true
                    lastPageRead = 24
                },
            )

            // Step 4: Re-export .tachibk via BackupCreator (using a fresh JvmSourcePreferenceStore instance
            // pointing to the same directory to also verify disk persistence across reload!)
            val reloadedSourcePrefs = JvmSourcePreferenceStore(env.sourcePrefsDir)
            val reExportCreator = createBackupCreator(
                database = database,
                appPreferenceStore = env.appPreferenceStore,
                sourcePreferenceStore = reloadedSourcePrefs,
                sourceManager = env.sourceManager,
                backupPreferences = env.backupPreferences,
            )
            val exportedFile = JvmPlatformFile(tempDir.resolve("pc_export.tachibk").toOkioPath())
            exportedFile.openSink().close() // ensure file exists as regular file
            val exportedUri = reExportCreator.backup(exportedFile, BackupOptions())
            exportedUri.shouldNotBeBlank()

            // Step 5: Decode the exported .tachibk and verify Android-compatible round-trip
            val exportedMeta = backupDecoder.decodeMetadata(exportedFile)
            val exportedEntries = backupDecoder.decodeEntries(exportedFile).toList()

            exportedMeta.entryCount shouldBe 1
            exportedEntries shouldHaveSize 1
            val exportedManga = exportedEntries.single()
            exportedManga.title shouldBe "Vinland Saga"
            exportedManga.url shouldBe "/manga/vinland-saga"
            exportedManga.source shouldBe 987654321L

            // Assert updated chapter progress is in the exported .tachibk
            val exportedChapter1 = exportedManga.chapters.first { it.url == "/chapter/1" }
            exportedChapter1.read shouldBe true
            exportedChapter1.lastPageRead shouldBe 0L

            val exportedChapter2 = exportedManga.chapters.first { it.url == "/chapter/2" }
            exportedChapter2.read shouldBe true
            exportedChapter2.lastPageRead shouldBe 24L

            // Assert categories, history, and tracking preserved
            exportedMeta.backup.backupCategories.map { it.name } shouldContainExactlyInAnyOrder
                listOf("Reading", "Favorites")
            exportedManga.categories shouldHaveSize 1
            exportedManga.history shouldHaveSize 1
            exportedManga.history.single().url shouldBe "/chapter/1"
            exportedManga.history.single().readDuration shouldBe 45_000L
            exportedManga.tracking shouldHaveSize 1
            exportedManga.tracking.single().syncId shouldBe 1
            exportedManga.tracking.single().mediaId shouldBe 642L
            exportedManga.tracking.single().lastChapterRead shouldBe 1f

            // Assert ALL original backupSourcePreferences (multiple keys/types) preserved intact!
            exportedMeta.backup.backupSourcePreferences shouldHaveSize 1
            val exportedSourcePrefs = exportedMeta.backup.backupSourcePreferences.single()
            exportedSourcePrefs.sourceKey shouldBe "source_987654321"
            exportedSourcePrefs.prefs shouldContainExactlyInAnyOrder listOf(
                BackupPreference("mirror_url", StringPreferenceValue("https://mirror.example.org")),
                BackupPreference("data_saver", BooleanPreferenceValue(true)),
                BackupPreference("page_quality", IntPreferenceValue(90)),
                BackupPreference("last_sync_ts", LongPreferenceValue(1_700_000_000_000L)),
                BackupPreference("zoom_scale", FloatPreferenceValue(1.25f)),
                BackupPreference("enabled_langs", StringSetPreferenceValue(setOf("en", "pt-BR"))),
            )
        } finally {
            driver.close()
        }
    }

    private fun openTestDatabase(fileName: String): Pair<SqlDriver, Database> {
        val dbPath = tempDir.resolve(fileName).toAbsolutePath().toString()
        lateinit var driver: SqlDriver
        val databaseRepository = DatabaseRepositoryImpl(lazy { driver })
        driver = createJvmSqlDriver(dbPath, databaseRepository)
        val database = DatabaseBindings.providesDatabase(driver)
        return driver to database
    }

    private fun buildSampleAndroidBackup(): Backup {
        return Backup(
            backupManga = listOf(
                BackupManga(
                    source = 987654321L,
                    url = "/manga/vinland-saga",
                    title = "Vinland Saga",
                    author = "Makoto Yukimura",
                    genre = listOf("Action", "Historical"),
                    favorite = true,
                    dateAdded = 1_700_000_000_000L,
                    chapters = listOf(
                        BackupChapter(
                            url = "/chapter/1",
                            name = "Chapter 1",
                            read = true,
                            lastPageRead = 0L,
                            chapterNumber = 1f,
                            dateFetch = 1_700_000_100_000L,
                        ),
                        BackupChapter(
                            url = "/chapter/2",
                            name = "Chapter 2",
                            read = false,
                            lastPageRead = 7L,
                            chapterNumber = 2f,
                            dateFetch = 1_700_000_200_000L,
                        ),
                    ),
                    categories = listOf(0L),
                    tracking = listOf(
                        BackupTracking(
                            syncId = 1,
                            libraryId = 100L,
                            mediaId = 642L,
                            title = "Vinland Saga",
                            lastChapterRead = 1f,
                            totalChapters = 210,
                            score = 9.5f,
                            status = 1,
                        ),
                    ),
                    history = listOf(
                        BackupHistory(
                            url = "/chapter/1",
                            lastRead = 1_700_000_300_000L,
                            readDuration = 45_000L,
                        ),
                    ),
                ),
            ),
            backupCategories = listOf(
                BackupCategory(name = "Reading", order = 0L, id = 1L, flags = 0L),
                BackupCategory(name = "Favorites", order = 1L, id = 2L, flags = 0L),
            ),
            backupSources = listOf(
                BackupSource(name = "Test Source", sourceId = 987654321L),
            ),
            backupSourcePreferences = listOf(
                BackupSourcePreferences(
                    sourceKey = "source_987654321",
                    prefs = listOf(
                        BackupPreference("mirror_url", StringPreferenceValue("https://mirror.example.org")),
                        BackupPreference("data_saver", BooleanPreferenceValue(true)),
                        BackupPreference("page_quality", IntPreferenceValue(90)),
                        BackupPreference("last_sync_ts", LongPreferenceValue(1_700_000_000_000L)),
                        BackupPreference("zoom_scale", FloatPreferenceValue(1.25f)),
                        BackupPreference("enabled_langs", StringSetPreferenceValue(setOf("en", "pt-BR"))),
                    ),
                ),
            ),
        )
    }

    private data class BackupTestEnv(
        val mangaRepository: MangaRepositoryImpl,
        val categoryRepository: CategoryRepositoryImpl,
        val chapterRepository: ChapterRepositoryImpl,
        val appPreferenceStore: JvmPreferenceStore,
        val sourcePrefsDir: okio.Path,
        val sourceManager: SourceManager,
        val backupPreferences: BackupPreferences,
        val backupRestorer: BackupRestorer,
    )

    private fun createBackupEnvironment(database: Database, prefsFolderName: String): BackupTestEnv {
        val prefsRoot = tempDir.resolve(prefsFolderName)
        val appPreferenceStore = JvmPreferenceStore(prefsRoot.resolve("app_prefs.json").toOkioPath())
        val sourcePrefsDir = prefsRoot.resolve("source_prefs").toOkioPath()
        val sourcePreferenceStore = JvmSourcePreferenceStore(sourcePrefsDir)

        val mangaRepository = MangaRepositoryImpl(database)
        val categoryRepository = CategoryRepositoryImpl(database)
        val chapterRepository = ChapterRepositoryImpl(database)
        val trackRepository = TrackRepositoryImpl(database)
        val stubSourceRepository = StubSourceRepositoryImpl(database)
        val extensionStoreRepository = FakeExtensionStoreRepository()
        val restoreRepository = RestoreRepositoryImpl(database, mangaRepository, chapterRepository, trackRepository)

        val getCategories = GetCategories(categoryRepository)
        val libraryPreferences = LibraryPreferences(appPreferenceStore)
        val backupPreferences = BackupPreferences(appPreferenceStore)
        val fetchInterval = FetchInterval(GetChaptersByMangaId(chapterRepository))

        val sourceManager = FakeSourceManager()

        val categoriesRestorer = CategoriesRestorer(categoryRepository, getCategories, libraryPreferences)
        val preferenceRestorer = PreferenceRestorer(
            getCategories = getCategories,
            preferenceStore = appPreferenceStore,
            sourcePreferenceStore = sourcePreferenceStore,
            restoreHooks = NoOpBackupRestoreHooks,
        )
        val extensionStoreRestorer = ExtensionStoreRestorer(extensionStoreRepository)
        val mangaRestorer = MangaRestorer(restoreRepository, getCategories, fetchInterval)

        val backupRestorer = BackupRestorer(
            progressListener = BackupProgressListener.NoOp,
            isSync = false,
            restoreHooks = NoOpBackupRestoreHooks,
            stringProvider = stringProvider,
            categoriesRestorer = categoriesRestorer,
            preferenceRestorer = preferenceRestorer,
            extensionStoreRestorer = extensionStoreRestorer,
            mangaRestorer = mangaRestorer,
            backupDecoder = backupDecoder,
            sourceManager = sourceManager,
            stubSourceRepository = stubSourceRepository,
        )

        return BackupTestEnv(
            mangaRepository = mangaRepository,
            categoryRepository = categoryRepository,
            chapterRepository = chapterRepository,
            appPreferenceStore = appPreferenceStore,
            sourcePrefsDir = sourcePrefsDir,
            sourceManager = sourceManager,
            backupPreferences = backupPreferences,
            backupRestorer = backupRestorer,
        )
    }

    private fun createBackupCreator(
        database: Database,
        appPreferenceStore: JvmPreferenceStore,
        sourcePreferenceStore: SourcePreferenceStore,
        sourceManager: SourceManager,
        backupPreferences: BackupPreferences,
    ): BackupCreator {
        val mangaRepository = MangaRepositoryImpl(database)
        val categoryRepository = CategoryRepositoryImpl(database)
        val chapterRepository = ChapterRepositoryImpl(database)
        val historyRepository = HistoryRepositoryImpl(database)
        val trackRepository = TrackRepositoryImpl(database)
        val extensionStoreRepository = FakeExtensionStoreRepository()

        val getFavorites = GetFavorites(mangaRepository)
        val getCategories = GetCategories(categoryRepository)
        val getExtensionStores = GetExtensionStores(extensionStoreRepository)

        val categoriesBackupCreator = CategoriesBackupCreator(getCategories)
        val mangaBackupCreator = MangaBackupCreator(
            mangaRepository = mangaRepository,
            chapterRepository = chapterRepository,
            categoryRepository = categoryRepository,
            historyRepository = historyRepository,
            trackRepository = trackRepository,
        )
        val preferenceBackupCreator = PreferenceBackupCreator(
            preferenceStore = appPreferenceStore,
            sourcePreferenceStore = sourcePreferenceStore,
        )
        val extensionStoresBackupCreator = ExtensionStoresBackupCreator(getExtensionStores)
        val sourcesBackupCreator = SourcesBackupCreator(sourceManager)
        val backupFileValidator = BackupFileValidator(
            sourceManager = sourceManager,
            trackerProvider = NoOpBackupTrackerProvider,
            backupDecoder = backupDecoder,
        )

        return BackupCreator(
            isAutoBackup = false,
            parser = protoBuf,
            platformFileFactory = JvmPlatformFileFactory(),
            appInfo = JvmBackupAppInfo(),
            stringProvider = stringProvider,
            getFavorites = getFavorites,
            backupPreferences = backupPreferences,
            mangaRepository = mangaRepository,
            categoriesBackupCreator = categoriesBackupCreator,
            mangaBackupCreator = mangaBackupCreator,
            preferenceBackupCreator = preferenceBackupCreator,
            extensionStoresBackupCreator = extensionStoresBackupCreator,
            sourcesBackupCreator = sourcesBackupCreator,
            backupFileValidator = backupFileValidator,
        )
    }

    private class FakeSourceManager : SourceManager {
        override val sources: Flow<List<Source>> = MutableStateFlow(emptyList())
        override suspend fun get(sourceKey: Long): Source? = null
        override suspend fun getOrStub(sourceKey: Long): Source = StubSource(sourceKey, "", "Stub $sourceKey")
        override suspend fun getAll(): List<Source> = emptyList()
        override suspend fun getOnlineSources(): List<CatalogueSource> = emptyList()
        override suspend fun getStubSources(): List<StubSource> = emptyList()
    }

    private class FakeExtensionStoreRepository : ExtensionStoreRepository {
        private val stores = mutableListOf<ExtensionStore>()
        override suspend fun insert(indexUrl: String): Result<Unit> = Result.success(Unit)
        override suspend fun insertFromPreference(indexUrl: String, name: String) {}
        override suspend fun upsert(store: ExtensionStore) {
            stores.removeAll { it.indexUrl == store.indexUrl }
            stores.add(store)
        }
        override suspend fun refreshAll() {}
        override suspend fun fetchExtensions(): List<Extension.Available> = emptyList()
        override suspend fun getAll(): List<ExtensionStore> = stores.toList()
        override fun getAllAsFlow(): Flow<List<ExtensionStore>> = MutableStateFlow(stores.toList())
        override fun getCountAsFlow(): Flow<Long> = MutableStateFlow(stores.size.toLong())
        override suspend fun remove(indexUrl: String) {
            stores.removeAll { it.indexUrl == indexUrl }
        }
    }
}
