package eu.kanade.tachiyomi.ui.manga

import eu.kanade.domain.chapter.model.toSChapter
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import mihon.domain.source.model.origins
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter

data class ChapterWebViewTarget(val sourceId: Long, val sourceName: String, val url: String)

/** Use each provider's original chapter metadata, without changing the download assignment. */
internal suspend fun chapterWebViewTargets(
    chapter: Chapter,
    defaultSourceId: Long,
    getSource: suspend (Long) -> Source?,
): List<ChapterWebViewTarget> {
    val origins = chapter.origins()
    val editions = if (origins.isEmpty()) {
        listOf(defaultSourceId to chapter.toSChapter())
    } else {
        origins.map { it.sourceId to it.toSChapter() }
    }
    return editions.mapNotNull { (sourceId, remoteChapter) ->
        val source = getSource(sourceId) as? HttpSource ?: return@mapNotNull null
        try {
            ChapterWebViewTarget(source.id, source.name, source.getChapterUrl(remoteChapter))
                .takeIf { it.url.isNotBlank() }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            source.logcat(LogPriority.ERROR, e) { "Failed to get chapter URL" }
            null
        }
    }.distinctBy { it.sourceId }
}
