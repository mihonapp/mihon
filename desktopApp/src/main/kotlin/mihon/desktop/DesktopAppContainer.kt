package mihon.desktop

import android.app.ShimApplication
import app.cash.sqldelight.db.SqlDriver
import eu.kanade.tachiyomi.data.backup.BackupDecoder
import eu.kanade.tachiyomi.data.backup.BackupFileValidator
import eu.kanade.tachiyomi.data.backup.BackupProgressListener
import eu.kanade.tachiyomi.data.backup.JvmBackupAppInfo
import eu.kanade.tachiyomi.data.backup.JvmBackupStringProvider
import eu.kanade.tachiyomi.data.backup.JvmSourcePreferenceStore
import eu.kanade.tachiyomi.data.backup.NoOpBackupRestoreHooks
import eu.kanade.tachiyomi.data.backup.NoOpBackupTrackerProvider
import eu.kanade.tachiyomi.data.backup.create.BackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.CategoriesBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.ExtensionStoresBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.MangaBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.PreferenceBackupCreator
import eu.kanade.tachiyomi.data.backup.create.creators.SourcesBackupCreator
import eu.kanade.tachiyomi.data.backup.restore.BackupRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.CategoriesRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.ExtensionStoreRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.MangaRestorer
import eu.kanade.tachiyomi.data.backup.restore.restorers.PreferenceRestorer
import eu.kanade.tachiyomi.network.JvmCookieJar
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.NetworkPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import mihon.data.database.DatabaseRepositoryImpl
import mihon.data.extension.repository.ExtensionStoreRepositoryImpl
import mihon.data.extension.service.ExtensionStoreService
import mihon.domain.extension.interactor.GetExtensionStores
import mihon.extension.compat.jvm.DexToJarConverter
import mihon.extension.compat.jvm.JvmExtensionLoader
import mihon.extension.compat.jvm.JvmExtensionManager
import mihon.extension.compat.jvm.JvmInjektBootstrap
import mihon.extension.compat.jvm.JvmSourceManager
import nl.adaptivity.xmlutil.serialization.XML
import okio.Path.Companion.toOkioPath
import tachiyomi.core.common.preference.JvmPreferenceStore
import tachiyomi.core.common.storage.JvmPlatformFileFactory
import tachiyomi.core.common.storage.JvmStorageFolderProvider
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
import tachiyomi.data.updates.UpdatesRepositoryImpl
import tachiyomi.domain.backup.service.BackupPreferences
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.history.interactor.GetHistory
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.interactor.FetchInterval
import tachiyomi.domain.manga.interactor.GetFavorites
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.storage.service.StoragePreferences
import tachiyomi.domain.updates.interactor.GetUpdates
import tachiyomi.source.local.JvmLocalSourceStringProvider
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.io.LocalSourceFileSystem

/**
 * Manual dependency container wiring Mihon Desktop to the shared KMP services.
 */
class DesktopAppContainer(
    val paths: DesktopPaths = DesktopPaths.default(),
) : AutoCloseable {

    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    val protoBuf: ProtoBuf = ProtoBuf

    val xml: XML = XML.v1 {
        defaultPolicy {
            ignoreUnknownChildren()
        }
    }

    val preferenceStore: JvmPreferenceStore
    val sourcePreferenceStore: JvmSourcePreferenceStore

    val cookieJar: JvmCookieJar
    val networkPreferences: NetworkPreferences
    val networkHelper: NetworkHelper

    val platformFileFactory: JvmPlatformFileFactory
    val storagePreferences: StoragePreferences
    val storageManager: StorageManager
    val libraryPreferences: LibraryPreferences
    val backupPreferences: BackupPreferences

    val sqlDriver: SqlDriver
    val databaseRepository: DatabaseRepositoryImpl
    val database: Database

    val mangaRepository: MangaRepositoryImpl
    val categoryRepository: CategoryRepositoryImpl
    val chapterRepository: ChapterRepositoryImpl
    val historyRepository: HistoryRepositoryImpl
    val trackRepository: TrackRepositoryImpl
    val updatesRepository: UpdatesRepositoryImpl
    val stubSourceRepository: StubSourceRepositoryImpl
    val extensionStoreService: ExtensionStoreService
    val extensionStoreRepository: ExtensionStoreRepositoryImpl
    val restoreRepository: RestoreRepositoryImpl

    val getFavorites: GetFavorites
    val getLibraryManga: GetLibraryManga
    val getCategories: GetCategories
    val getChaptersByMangaId: GetChaptersByMangaId
    val getHistory: GetHistory
    val getUpdates: GetUpdates
    val updateChapter: UpdateChapter
    val upsertHistory: UpsertHistory
    val getExtensionStores: GetExtensionStores
    val fetchInterval: FetchInterval

    val localSourceFileSystem: LocalSourceFileSystem
    val localCoverManager: LocalCoverManager
    val localSource: LocalSource
    val shimApplication: ShimApplication
    val extensionManager: JvmExtensionManager
    val sourceManager: JvmSourceManager

    val backupStringProvider: JvmBackupStringProvider
    val backupAppInfo: JvmBackupAppInfo
    val backupDecoder: BackupDecoder
    val backupFileValidator: BackupFileValidator
    val backupCreator: BackupCreator
    val backupRestorer: BackupRestorer

    init {
        paths.ensureDirectories()

        preferenceStore = JvmPreferenceStore(paths.appPrefsFile.toOkioPath())
        sourcePreferenceStore = JvmSourcePreferenceStore(paths.sourcePrefsDir.toOkioPath())

        cookieJar = JvmCookieJar(paths.cookiesFile.toOkioPath())
        networkPreferences = NetworkPreferences(
            preferenceStore = preferenceStore,
            isDebugBuild = false,
        )
        networkHelper = NetworkHelper(
            cacheDir = paths.httpCacheDir,
            preferences = networkPreferences,
            cookieJar = cookieJar,
        )

        platformFileFactory = JvmPlatformFileFactory()
        storagePreferences = StoragePreferences(
            folderProvider = JvmStorageFolderProvider(paths.storageDir),
            preferenceStore = preferenceStore,
        )
        storageManager = StorageManager(
            scope = scope,
            fileFactory = platformFileFactory,
            storagePreferences = storagePreferences,
        )
        libraryPreferences = LibraryPreferences(preferenceStore)
        backupPreferences = BackupPreferences(preferenceStore)

        lateinit var driverRef: SqlDriver
        databaseRepository = DatabaseRepositoryImpl(lazy { driverRef })
        driverRef = createJvmSqlDriver(paths.databaseFile.absolutePath, databaseRepository)
        sqlDriver = driverRef
        database = DatabaseBindings.providesDatabase(sqlDriver)

        mangaRepository = MangaRepositoryImpl(database)
        categoryRepository = CategoryRepositoryImpl(database)
        chapterRepository = ChapterRepositoryImpl(database)
        historyRepository = HistoryRepositoryImpl(database)
        trackRepository = TrackRepositoryImpl(database)
        updatesRepository = UpdatesRepositoryImpl(database)
        stubSourceRepository = StubSourceRepositoryImpl(database)
        extensionStoreService = ExtensionStoreService(
            network = networkHelper,
            json = json,
            protoBuf = protoBuf,
        )
        extensionStoreRepository = ExtensionStoreRepositoryImpl(
            scope = scope,
            service = extensionStoreService,
            database = database,
        )
        restoreRepository = RestoreRepositoryImpl(
            database = database,
            mangaRepository = mangaRepository,
            chapterRepository = chapterRepository,
            trackRepository = trackRepository,
        )

        getFavorites = GetFavorites(mangaRepository)
        getLibraryManga = GetLibraryManga(mangaRepository)
        getCategories = GetCategories(categoryRepository)
        getChaptersByMangaId = GetChaptersByMangaId(chapterRepository)
        getHistory = GetHistory(historyRepository)
        getUpdates = GetUpdates(updatesRepository)
        updateChapter = UpdateChapter(chapterRepository)
        upsertHistory = UpsertHistory(historyRepository)
        getExtensionStores = GetExtensionStores(extensionStoreRepository)
        fetchInterval = FetchInterval(getChaptersByMangaId)

        shimApplication = ShimApplication(
            sourcePreferenceStore = sourcePreferenceStore,
            cacheDir = paths.cacheDir,
        )
        // Register JVM singletons before loading extensions so HttpSource and extension code can resolve them.
        JvmInjektBootstrap.initialize(
            networkHelper = networkHelper,
            application = shimApplication,
            protoBuf = protoBuf,
            xml = xml,
            json = json,
        )

        localSourceFileSystem = LocalSourceFileSystem(storageManager)
        localCoverManager = LocalCoverManager(localSourceFileSystem)
        localSource = LocalSource(
            stringProvider = JvmLocalSourceStringProvider(),
            fileSystem = localSourceFileSystem,
            coverManager = localCoverManager,
            json = json,
            xml = xml,
        )

        val extensionLoader = JvmExtensionLoader(DexToJarConverter(paths.cacheDir))
        extensionManager = JvmExtensionManager(
            extensionsDir = paths.extensionsDir,
            loader = extensionLoader,
        )
        sourceManager = JvmSourceManager(
            scope = scope,
            extensionManager = extensionManager,
            stubSourceRepository = stubSourceRepository,
            localSource = localSource,
        )

        backupStringProvider = JvmBackupStringProvider()
        backupAppInfo = JvmBackupAppInfo()
        backupDecoder = BackupDecoder(
            parser = protoBuf,
            stringProvider = backupStringProvider,
        )
        backupFileValidator = BackupFileValidator(
            sourceManager = sourceManager,
            trackerProvider = NoOpBackupTrackerProvider,
            backupDecoder = backupDecoder,
        )
        backupCreator = BackupCreator(
            isAutoBackup = false,
            parser = protoBuf,
            platformFileFactory = platformFileFactory,
            appInfo = backupAppInfo,
            stringProvider = backupStringProvider,
            getFavorites = getFavorites,
            backupPreferences = backupPreferences,
            mangaRepository = mangaRepository,
            categoriesBackupCreator = CategoriesBackupCreator(getCategories),
            mangaBackupCreator = MangaBackupCreator(
                mangaRepository = mangaRepository,
                chapterRepository = chapterRepository,
                categoryRepository = categoryRepository,
                historyRepository = historyRepository,
                trackRepository = trackRepository,
            ),
            preferenceBackupCreator = PreferenceBackupCreator(
                preferenceStore = preferenceStore,
                sourcePreferenceStore = sourcePreferenceStore,
            ),
            extensionStoresBackupCreator = ExtensionStoresBackupCreator(getExtensionStores),
            sourcesBackupCreator = SourcesBackupCreator(sourceManager),
            backupFileValidator = backupFileValidator,
        )
        backupRestorer = createBackupRestorer()
    }

    fun createBackupRestorer(
        progressListener: BackupProgressListener = BackupProgressListener.NoOp,
        isSync: Boolean = false,
    ): BackupRestorer {
        return BackupRestorer(
            progressListener = progressListener,
            isSync = isSync,
            restoreHooks = NoOpBackupRestoreHooks,
            stringProvider = backupStringProvider,
            categoriesRestorer = CategoriesRestorer(
                categoryRepository = categoryRepository,
                getCategories = getCategories,
                libraryPreferences = libraryPreferences,
            ),
            preferenceRestorer = PreferenceRestorer(
                getCategories = getCategories,
                preferenceStore = preferenceStore,
                sourcePreferenceStore = sourcePreferenceStore,
                restoreHooks = NoOpBackupRestoreHooks,
            ),
            extensionStoreRestorer = ExtensionStoreRestorer(extensionStoreRepository),
            mangaRestorer = MangaRestorer(
                restoreRepository = restoreRepository,
                getCategories = getCategories,
                fetchInterval = fetchInterval,
            ),
            backupDecoder = backupDecoder,
            sourceManager = sourceManager,
            stubSourceRepository = stubSourceRepository,
        )
    }

    override fun close() {
        scope.cancel()
        extensionManager.close()
        sqlDriver.close()
    }
}
