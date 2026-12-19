package eu.kanade.tachiyomi.data.download

import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga

class DownloadProgressTest {
    @Test
    fun `replacing a queued chapter exposes the running attempt during continuous progress`() = runTest {
        val source = mockk<HttpSource>()
        val manga = Manga.create()
        val chapter = Chapter.create()
        val queue = MutableStateFlow(listOf(Download(source, manga, chapter)))
        val observed = mutableListOf<Int>()
        backgroundScope.launch {
            queue.flatMapLatest { it.single().progressFlow }.collect { observed.add(it) }
        }
        delay(10)
        val page = Page()
        val running = Download(source, manga, chapter).apply {
            status = Download.State.DOWNLOADING
            pages = listOf(page, Page())
        }
        queue.value = listOf(running)
        for (progress in 10..100 step 10) {
            page.progress = progress
            delay(10)
        }
        observed.any { it in 1..49 } shouldBe true
        observed.last() shouldBe 50
    }
}
