package mihon.domain.source.service

import eu.kanade.tachiyomi.source.model.SChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.service.ChapterRecognition

object LinkedSourceScanlators {
    data class Summary(val chapterCount: Int, val firstChapter: Double?, val lastChapter: Double?)

    private fun SChapter.groups() = scanlators.map { it.trim() }.distinctBy { it.lowercase() }.ifEmpty { listOf("") }

    // A blank entry represents unnamed releases and must remain selectable alongside named groups.
    fun available(chapters: List<SChapter>): Set<String> = chapters.flatMap { it.groups() }
        .distinctBy { it.lowercase() }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)
        .toSet()

    fun match(groups: Set<String>, preferences: List<String?>): String? {
        for (preference in preferences) {
            val name = preference?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            groups.firstOrNull { it.equals(name, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    fun preferred(summaries: Map<String, Summary>, preferences: List<String?>): String? =
        match(summaries.keys, preferences)
            ?: summaries.filterKeys { it.isNotBlank() }.maxByOrNull { it.value.chapterCount }?.key

    fun summaries(title: String, chapters: List<SChapter>): Map<String, Summary> {
        val recognized = ChapterRecognition.parseChapterNumbers(
            title,
            chapters.map { Chapter.create().copy(name = it.name, number = it.number) },
        )
        val numbered = chapters.zip(recognized).flatMap { (chapter, numbering) ->
            val number = numbering.chapter?.let(ChapterRecognition::toDouble)
            chapter.groups().map { it.lowercase() to number }
        }.groupBy({ it.first }, { it.second })
        return available(chapters).associateWith { scanlator ->
            val entries = numbered.getValue(scanlator.lowercase())
            val numbers = entries.filterNotNull()
            Summary(entries.size, numbers.minOrNull(), numbers.maxOrNull())
        }
    }
}
