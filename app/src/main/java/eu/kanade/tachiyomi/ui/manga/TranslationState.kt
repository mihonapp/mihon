package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.download.model.Download
import mihon.domain.translate.model.findSameChapter
import tachiyomi.domain.chapter.model.Chapter

/** Whether the English version of a downloaded chapter is there for its speech bubbles. */
enum class TranslationState {
    Missing,
    Loading,
    Ready,
}

/**
 * The English version of an entry.
 *
 * @property readyIds the chapters that can be read offline.
 * @property downloads the state of the queued chapters by id.
 */
class EnglishVersion(
    val title: String,
    chapters: List<Chapter>,
    private val readyIds: Set<Long>,
    private val downloads: Map<Long, Download.State>,
) {
    private val chaptersByNumber = chapters.groupBy { it.number }

    fun getState(original: Chapter): TranslationState {
        val chapter = chaptersByNumber[original.number].orEmpty().findSameChapter(original)
        return when {
            chapter == null -> TranslationState.Missing
            chapter.id in readyIds -> TranslationState.Ready
            downloads[chapter.id].let { it != null && it != Download.State.ERROR } -> TranslationState.Loading
            else -> TranslationState.Missing
        }
    }
}

/**
 * The state for a chapter, or null for one that isn't downloaded, whose English version only loads while reading.
 *
 * @param isQueued the chapter stays in the download queue until its English version has been looked for.
 */
fun getTranslationState(
    chapter: Chapter,
    downloadState: Download.State,
    isQueued: Boolean,
    englishVersion: EnglishVersion?,
): TranslationState? = when (downloadState) {
    Download.State.NOT_DOWNLOADED, Download.State.ERROR -> null
    Download.State.QUEUE, Download.State.DOWNLOADING -> TranslationState.Loading
    Download.State.DOWNLOADED -> {
        val state = englishVersion?.getState(chapter) ?: TranslationState.Missing
        if (state == TranslationState.Missing && isQueued) TranslationState.Loading else state
    }
}
