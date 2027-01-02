package tachiyomi.domain.chapter.model

data class ReadingProgress(val volume: Double?, val number: Double?)

fun Chapter.toReadingProgress(): ReadingProgress {
    return ReadingProgress(
        volume = volume?.value?.takeIf { it >= 0 },
        number = (number?.value ?: 0.0).coerceAtLeast(0.0),
    )
}

fun List<Chapter>.toReadingProgress(): ReadingProgress {
    val read = filter { it.read }
    if (read.isEmpty()) return ReadingProgress(null, null)

    return ReadingProgress(
        volume = read.mapNotNull { it.volume?.value }.maxOrNull()?.takeIf { it >= 0 },
        number = (read.mapNotNull { it.number?.value }.maxOrNull() ?: 0.0).coerceAtLeast(0.0),
    )
}
