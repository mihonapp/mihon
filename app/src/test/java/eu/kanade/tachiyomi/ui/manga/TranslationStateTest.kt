package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.data.download.model.Download
import io.kotest.matchers.shouldBe
import mihon.core.common.MangaOrdinal
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class TranslationStateTest {

    private val english = EnglishVersion(
        title = "English",
        chapters = (1..4).map { chapter(id = 10L + it, number = it) },
        readyIds = setOf(11),
        downloads = mapOf(12L to Download.State.DOWNLOADING, 13L to Download.State.ERROR),
    )

    @Test
    fun `follows the English version of a downloaded chapter`() {
        stateOf(number = 1) shouldBe TranslationState.Ready
        stateOf(number = 2) shouldBe TranslationState.Loading
        stateOf(number = 3) shouldBe TranslationState.Missing
        stateOf(number = 4) shouldBe TranslationState.Missing
        stateOf(number = 5) shouldBe TranslationState.Missing
        stateOf(number = 1, englishVersion = null) shouldBe TranslationState.Missing
    }

    @Test
    fun `is loading until the English version has been looked for`() {
        stateOf(number = 1, downloadState = Download.State.QUEUE) shouldBe TranslationState.Loading
        stateOf(number = 5, isQueued = true) shouldBe TranslationState.Loading
    }

    @Test
    fun `has no state for a chapter that isn't downloaded`() {
        stateOf(number = 1, downloadState = Download.State.NOT_DOWNLOADED) shouldBe null
    }

    private fun stateOf(
        number: Int,
        downloadState: Download.State = Download.State.DOWNLOADED,
        isQueued: Boolean = false,
        englishVersion: EnglishVersion? = english,
    ) = getTranslationState(chapter(id = 1, number = number), downloadState, isQueued, englishVersion)

    private fun chapter(id: Long, number: Int) =
        Chapter.create().copy(id = id, number = MangaOrdinal(number.toString()))
}
