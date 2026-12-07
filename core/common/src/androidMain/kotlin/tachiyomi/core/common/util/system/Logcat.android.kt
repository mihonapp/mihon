package tachiyomi.core.common.util.system

import logcat.asLog
import logcat.logcat as squareLogcat

actual inline fun Any.logcat(
    priority: LogPriority,
    throwable: Throwable?,
    message: () -> String,
) = squareLogcat(priority = priority.toSquareLogPriority()) {
    var msg = message()
    if (throwable != null) {
        if (msg.isNotBlank()) msg += "\n"
        msg += throwable.asLog()
    }
    msg
}

/**
 * Compatibility overload for Android callers that still pass `com.squareup.logcat`'s [logcat.LogPriority].
 * `priority` has no default so callers omitting it resolve unambiguously to the expect/actual overload.
 */
inline fun Any.logcat(
    priority: logcat.LogPriority,
    throwable: Throwable? = null,
    message: () -> String = { "" },
) = squareLogcat(priority = priority) {
    var msg = message()
    if (throwable != null) {
        if (msg.isNotBlank()) msg += "\n"
        msg += throwable.asLog()
    }
    msg
}

@PublishedApi
internal fun LogPriority.toSquareLogPriority(): logcat.LogPriority = when (this) {
    LogPriority.VERBOSE -> logcat.LogPriority.VERBOSE
    LogPriority.DEBUG -> logcat.LogPriority.DEBUG
    LogPriority.INFO -> logcat.LogPriority.INFO
    LogPriority.WARN -> logcat.LogPriority.WARN
    LogPriority.ERROR -> logcat.LogPriority.ERROR
    LogPriority.ASSERT -> logcat.LogPriority.ASSERT
}
