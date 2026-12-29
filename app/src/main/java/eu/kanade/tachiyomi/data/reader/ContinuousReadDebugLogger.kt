package eu.kanade.tachiyomi.data.reader

import android.content.Context
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.util.CrashLogUtil
import eu.kanade.tachiyomi.util.storage.getUriCompat
import eu.kanade.tachiyomi.util.system.startActivityOrToast
import eu.kanade.tachiyomi.util.system.toShareIntent
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import tachiyomi.i18n.MR
import java.io.File
import kotlin.time.Clock
import kotlin.time.Instant

@Inject
@SingleIn(AppScope::class)
class ContinuousReadDebugLogger(
    private val context: Context,
    private val readerPreferences: ReaderPreferences,
    private val crashLogUtil: CrashLogUtil,
) {

    private val lock = Any()

    @Volatile
    private var sessionStartedAt: Instant? = null

    private fun logFile(): File {
        val dir = context.externalCacheDir ?: context.cacheDir
        return File(dir, LOG_FILE_NAME)
    }

    fun isCollecting(): Boolean = readerPreferences.continuousReadDebugCollecting.get()

    fun startCollection() {
        readerPreferences.continuousReadDebugCollecting.set(true)
        sessionStartedAt = Clock.System.now()
        synchronized(lock) {
            val file = logFile()
            if (file.exists()) {
                file.delete()
            }
            file.parentFile?.mkdirs()
            file.writeText(buildSessionHeader())
        }
    }

    fun stopCollection() {
        log("session", "Collection stopped")
        readerPreferences.continuousReadDebugCollecting.set(false)
    }

    fun log(category: String, message: String) {
        if (!isCollecting()) return
        val tz = TimeZone.currentSystemDefault()
        val time = Clock.System.now().toLocalDateTime(tz)
        val line = "$time [$category] $message\n"
        synchronized(lock) {
            logFile().appendText(line)
        }
    }

    fun status(): Status {
        ensureLogFileIfCollecting()
        val file = logFile()
        val exists = file.exists()
        val bytes = if (exists) file.length() else 0L
        val lines = if (exists && bytes > 0) {
            file.readLines().size
        } else {
            0
        }
        return Status(
            collecting = isCollecting(),
            startedAt = sessionStartedAt,
            lineCount = lines,
            sizeBytes = bytes,
        )
    }

    suspend fun shareLog() = withContext(Dispatchers.IO) {
        ensureLogFileIfCollecting()
        val file = logFile()
        if (!file.exists() || file.length() == 0L) {
            withContext(Dispatchers.Main) {
                context.toast(MR.strings.pref_continuous_read_debug_empty)
            }
            return@withContext
        }
        try {
            val uri = file.getUriCompat(context)
            withContext(Dispatchers.Main) {
                context.startActivityOrToast(uri.toShareIntent(context, "text/plain"))
            }
        } catch (_: Throwable) {
            withContext(Dispatchers.Main) {
                context.toast("Failed to share log")
            }
        }
    }

    private fun ensureLogFileIfCollecting() {
        if (!isCollecting()) return
        val file = logFile()
        if (file.exists() && file.length() > 0L) return
        startCollection()
    }

    private fun buildSessionHeader(): String {
        val started = sessionStartedAt ?: Clock.System.now()
        return buildString {
            appendLine("Continuous read debug log")
            appendLine("Started: $started")
            appendLine()
            appendLine(crashLogUtil.getDebugInfo())
            appendLine()
        }
    }

    data class Status(
        val collecting: Boolean,
        val startedAt: Instant?,
        val lineCount: Int,
        val sizeBytes: Long,
    )

    companion object {
        private const val LOG_FILE_NAME = "continuous_read_debug.log"
    }
}
