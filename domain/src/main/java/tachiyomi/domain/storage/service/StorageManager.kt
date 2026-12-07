package tachiyomi.domain.storage.service

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import logcat.LogPriority
import mihon.core.metro.AppCoroutineScope
import tachiyomi.core.common.util.system.logcat
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Inject
@SingleIn(AppScope::class)
class StorageManager(
    @AppCoroutineScope private val scope: CoroutineScope,
    private val context: Context,
    storagePreferences: StoragePreferences,
) {

    @Volatile
    private var baseDirLazy: Lazy<UniFile?> = lazy { getBaseDir(storagePreferences.baseStorageDirectory.get()) }
    private val baseDir: UniFile?
        get() = baseDirLazy.value

    // On SAF, createDirectory lists the whole base directory to find an existing child, so a resolved child
    // is reused while it's under the current base directory and still exists; it can be deleted outside the app
    private val childDirectories = ConcurrentHashMap<String, Pair<UniFile, UniFile>>()

    private val _changes: Channel<Unit> = Channel(Channel.UNLIMITED)
    val changes = _changes.receiveAsFlow()
        .shareIn(scope, SharingStarted.Lazily, 1)

    init {
        storagePreferences.baseStorageDirectory.changes()
            .drop(1)
            .distinctUntilChanged()
            .onEach { uri ->
                baseDirLazy = lazyOf(getBaseDir(uri))
                baseDir?.let { parent ->
                    parent.createDirectory(AUTOMATIC_BACKUPS_PATH)
                    parent.createDirectory(LOCAL_SOURCE_PATH)
                    parent.createDirectory(DOWNLOADS_PATH).also {
                        DiskUtil.createNoMediaFile(it, context)
                    }
                }
                _changes.send(Unit)
            }
            .launchIn(scope)
    }

    private fun getBaseDir(uri: String): UniFile? {
        return UniFile.fromUri(context, uri.toUri())
            .takeIf { it?.exists() == true }
    }

    fun canWriteTo(directory: UniFile): Boolean {
        return try {
            if (!directory.exists() || !directory.isDirectory) return false

            val downloads = directory.findFile(DOWNLOADS_PATH)
            val backups = directory.findFile(AUTOMATIC_BACKUPS_PATH)
            if (downloads?.isDirectory == false || backups?.isDirectory == false ||
                directory.findFile(LOCAL_SOURCE_PATH)?.isDirectory == false
            ) {
                return false
            }

            val testName = "$STORAGE_TEST_PREFIX${UUID.randomUUID()}"
            checkAndDeleteTestEntry(directory.createDirectory(testName)) { testRoot ->
                if (directory.findFile(testName)?.uri != testRoot.uri) return@checkAndDeleteTestEntry false

                val backupDir = backups ?: testRoot.createDirectory(AUTOMATIC_BACKUPS_PATH)
                val backupFile = backupDir?.createFile("$testName.tachibk")
                if (!checkAndDeleteTestEntry(backupFile, ::checkBackup)) return@checkAndDeleteTestEntry false

                if (downloads == null) {
                    val testDownloads = testRoot.createAndReopenDirectory(DOWNLOADS_PATH)
                    testDownloads != null && checkChapterDownload(testDownloads)
                } else {
                    checkAndDeleteTestEntry(downloads.createDirectory(testName)) { testDownloads ->
                        downloads.findFile(testName)?.uri == testDownloads.uri && checkChapterDownload(testDownloads)
                    }
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            false
        }
    }

    private fun checkBackup(file: UniFile): Boolean {
        file.openOutputStream().use { output ->
            (output as? FileOutputStream)?.channel?.truncate(0)
            output.write(STORAGE_TEST_BYTE)
        }
        return context.contentResolver.openInputStream(file.uri)?.use { it.read() == STORAGE_TEST_BYTE } == true
    }

    private fun checkChapterDownload(downloadsDir: UniFile): Boolean {
        val sourceDir = downloadsDir.createAndReopenDirectory(STORAGE_TEST_SOURCE_DIR) ?: return false
        val mangaDir = sourceDir.createAndReopenDirectory(STORAGE_TEST_MANGA_DIR) ?: return false

        var chapterDir = mangaDir.createDirectory(STORAGE_TEST_CHAPTER_DIR_TMP) ?: return false
        var pageFile = chapterDir.createFile(STORAGE_TEST_PAGE_FILE_TMP) ?: return false

        pageFile.openOutputStream().use { output ->
            output.write(STORAGE_TEST_BYTE)
        }

        if (!pageFile.renameTo(STORAGE_TEST_PAGE_FILE)) return false
        pageFile = chapterDir.findFile(STORAGE_TEST_PAGE_FILE) ?: return false
        pageFile.openInputStream().use { input ->
            if (input.read() != STORAGE_TEST_BYTE) return false
        }
        if (chapterDir.listFiles().orEmpty().none { it.name == STORAGE_TEST_PAGE_FILE }) return false

        val comicInfoFile = chapterDir.createFile(STORAGE_TEST_COMIC_INFO_FILE) ?: return false
        comicInfoFile.openOutputStream().use { output ->
            output.write(STORAGE_TEST_COMIC_INFO_CONTENT)
        }

        val archiveFile = mangaDir.createFile(STORAGE_TEST_ARCHIVE_FILE_TMP) ?: return false
        val descriptor = context.contentResolver.openFileDescriptor(archiveFile.uri, "wt") ?: return false
        ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { output ->
            output.write(STORAGE_TEST_BYTE)
        }
        if (!archiveFile.renameTo(STORAGE_TEST_ARCHIVE_FILE)) return false
        if (mangaDir.findFile(STORAGE_TEST_ARCHIVE_FILE) == null) return false

        if (!chapterDir.renameTo(STORAGE_TEST_CHAPTER_DIR)) return false
        chapterDir = mangaDir.findFile(STORAGE_TEST_CHAPTER_DIR) ?: return false
        pageFile = chapterDir.findFile(STORAGE_TEST_PAGE_FILE) ?: return false
        if (chapterDir.findFile(STORAGE_TEST_COMIC_INFO_FILE) == null) return false
        if (chapterDir.listFiles().orEmpty().none { it.name == pageFile.name }) return false

        DiskUtil.createNoMediaFile(chapterDir, context)
        return true
    }

    private fun UniFile.createAndReopenDirectory(name: String): UniFile? {
        val created = createDirectory(name) ?: return null
        return created.takeIf { createDirectory(name)?.uri == it.uri }
    }

    private fun checkAndDeleteTestEntry(entry: UniFile?, check: (UniFile) -> Boolean): Boolean {
        if (entry == null) return false
        var deleted = false
        try {
            deleted = check(entry) && entry.delete()
            return deleted
        } finally {
            if (!deleted) deleteStorageTestFile(entry)
        }
    }

    private fun deleteStorageTestFile(file: UniFile) {
        try {
            file.listFiles().orEmpty().forEach(::deleteStorageTestFile)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
        }

        try {
            if (!file.delete()) {
                logcat(LogPriority.ERROR) { "Failed to delete storage test file: ${file.uri}" }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
        }
    }

    fun getAutomaticBackupsDirectory(): UniFile? {
        return getChildDirectory(AUTOMATIC_BACKUPS_PATH)
    }

    fun getDownloadsDirectory(): UniFile? {
        return getChildDirectory(DOWNLOADS_PATH)
    }

    fun getLocalSourceDirectory(): UniFile? {
        return getChildDirectory(LOCAL_SOURCE_PATH)
    }

    private fun getChildDirectory(name: String): UniFile? {
        val parent = baseDir ?: return null
        childDirectories[name]
            ?.takeIf { (cachedParent, directory) -> cachedParent === parent && directory.exists() }
            ?.let { (_, directory) -> return directory }
        return parent.createDirectory(name)?.also { childDirectories[name] = parent to it }
    }
}

private const val AUTOMATIC_BACKUPS_PATH = "autobackup"
private const val DOWNLOADS_PATH = "downloads"
private const val LOCAL_SOURCE_PATH = "local"
private const val STORAGE_TEST_PREFIX = "mihon_storage_test_"
private const val STORAGE_TEST_SOURCE_DIR = "source"
private const val STORAGE_TEST_MANGA_DIR = "manga"
private const val STORAGE_TEST_CHAPTER_DIR_TMP = "chapter_tmp"
private const val STORAGE_TEST_CHAPTER_DIR = "chapter"
private const val STORAGE_TEST_PAGE_FILE_TMP = "001.tmp"
private const val STORAGE_TEST_PAGE_FILE = "001.jpg"
private const val STORAGE_TEST_COMIC_INFO_FILE = "ComicInfo.xml"
private const val STORAGE_TEST_ARCHIVE_FILE_TMP = "chapter.cbz_tmp"
private const val STORAGE_TEST_ARCHIVE_FILE = "chapter.cbz"
private const val STORAGE_TEST_BYTE = 0
private val STORAGE_TEST_COMIC_INFO_CONTENT = "<ComicInfo />".toByteArray()
