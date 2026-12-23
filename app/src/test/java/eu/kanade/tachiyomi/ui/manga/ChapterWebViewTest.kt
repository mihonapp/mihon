package eu.kanade.tachiyomi.ui.manga

import eu.kanade.tachiyomi.source.online.HttpSource
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import mihon.domain.source.model.ChapterOrigin
import mihon.domain.source.model.assignedSourceId
import mihon.domain.source.model.withAssignedSource
import mihon.domain.source.model.withChapterOrigins
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ChapterWebViewTest {
    @Test
    fun `linked chapter opens each provider original URL without changing its assignment`() = runTest {
        val chapter = Chapter.create().copy(
            url = "mihon://number:1",
            memo = JsonObject(emptyMap()).withChapterOrigins(
                listOf(origin(1, "/first"), origin(2, "/second")),
            ).withAssignedSource(2),
        )
        val sources = mapOf(1L to source(1, "/first"), 2L to source(2, "/second"))
        chapterWebViewTargets(chapter, 1, sources::get) shouldBe listOf(
            ChapterWebViewTarget(1, "Source 1", "https://source1/first"),
            ChapterWebViewTarget(2, "Source 2", "https://source2/second"),
        )
        chapter.url shouldBe "mihon://number:1"
        chapter.assignedSourceId() shouldBe 2L
    }

    @Test
    fun `missing linked provider is skipped without routing its URL through another source`() = runTest {
        val chapter = Chapter.create().copy(
            memo = JsonObject(emptyMap()).withChapterOrigins(
                listOf(origin(1, "/missing"), origin(2, "/second")),
            ),
        )
        val sources = mapOf(2L to source(2, "/second"))
        chapterWebViewTargets(chapter, 1, sources::get).single().sourceId shouldBe 2L
        chapterWebViewTargets(chapter, 1) { null } shouldBe emptyList()
    }

    @Test
    fun `ordinary chapter uses its original source and URL`() = runTest {
        val chapter = Chapter.create().copy(url = "/ordinary")
        val sources = mapOf(1L to source(1, "/ordinary"))
        chapterWebViewTargets(chapter, 1, sources::get) shouldBe listOf(
            ChapterWebViewTarget(1, "Source 1", "https://source1/ordinary"),
        )
    }

    private fun source(id: Long, expectedUrl: String): HttpSource = mockk {
        every { this@mockk.id } returns id
        every { name } returns "Source $id"
        every { getChapterUrl(match { it.url == expectedUrl }) } returns "https://source$id$expectedUrl"
    }

    private fun origin(id: Long, url: String) = ChapterOrigin(
        id,
        url,
        "Chapter 1",
        null,
        0,
        1f,
        JsonObject(emptyMap()),
    )
}
