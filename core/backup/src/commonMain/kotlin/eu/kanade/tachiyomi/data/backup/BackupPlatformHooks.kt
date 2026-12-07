package eu.kanade.tachiyomi.data.backup

import dev.icerock.moko.resources.StringResource

interface BackupTrackerProvider {
    fun getMissingTrackerNames(trackerIds: Set<Int>): List<String>
}

object NoOpBackupTrackerProvider : BackupTrackerProvider {
    override fun getMissingTrackerNames(trackerIds: Set<Int>): List<String> = emptyList()
}

interface BackupRestoreHooks {
    suspend fun onLibraryEntriesRestored() {}
    suspend fun onAppPreferencesRestored() {}
    fun writeErrorLog(lines: List<String>): ErrorLogLocation? = null

    data class ErrorLogLocation(
        val parent: String?,
        val fileName: String?,
    )
}

object NoOpBackupRestoreHooks : BackupRestoreHooks

interface BackupAppInfo {
    val applicationId: String
}

interface BackupStringProvider {
    fun getString(resource: StringResource): String
}

interface BackupProgressListener {
    fun onRestoreProgress(
        content: String,
        progress: Int,
        maxAmount: Int,
        isSync: Boolean,
    ) {}

    fun onRestoreComplete(
        time: Long,
        errorCount: Int,
        path: String?,
        file: String?,
        isSync: Boolean,
    ) {}

    object NoOp : BackupProgressListener
}
