package eu.kanade.tachiyomi.data.backup

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.backup.create.BackupCreateWorker
import eu.kanade.tachiyomi.data.download.DownloadCache
import eu.kanade.tachiyomi.data.library.LibraryUpdateWorker
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.util.system.createFileInCacheDir

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidBackupTrackerProvider(
    private val trackerManager: TrackerManager,
) : BackupTrackerProvider {

    override fun getMissingTrackerNames(trackerIds: Set<Int>): List<String> {
        return trackerIds
            .mapNotNull { trackerManager.get(it.toLong()) }
            .filter { !it.isLoggedIn }
            .map { it.name }
            .sorted()
    }
}

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidBackupRestoreHooks(
    private val context: Context,
    private val downloadCache: DownloadCache,
) : BackupRestoreHooks {

    override suspend fun onLibraryEntriesRestored() {
        downloadCache.invalidateCache()
    }

    override suspend fun onAppPreferencesRestored() {
        LibraryUpdateWorker.setupTask(context)
        BackupCreateWorker.setupTask(context)
    }

    override fun writeErrorLog(lines: List<String>): BackupRestoreHooks.ErrorLogLocation {
        val file = context.createFileInCacheDir("kybio_restore_error.txt")
        file.bufferedWriter().use { out ->
            lines.forEach { line ->
                out.write("$line\n")
            }
        }
        return BackupRestoreHooks.ErrorLogLocation(
            parent = file.parent,
            fileName = file.name,
        )
    }
}

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class AndroidBackupAppInfo : BackupAppInfo {

    override val applicationId: String = BuildConfig.APPLICATION_ID
}
