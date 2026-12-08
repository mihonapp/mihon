package tachiyomi.core.common.util.system

actual inline fun Any.logcat(
    priority: LogPriority,
    throwable: Throwable?,
    message: () -> String,
) {
    val tag = this::class.simpleName ?: "Kybio"
    val msg = message()
    val stream = if (priority >= LogPriority.WARN) System.err else System.out
    val line = buildString {
        append('[')
        append(priority.name)
        append("] ")
        append(tag)
        if (msg.isNotBlank()) {
            append(": ")
            append(msg)
        }
    }
    stream.println(line)
    throwable?.printStackTrace(stream)
}
