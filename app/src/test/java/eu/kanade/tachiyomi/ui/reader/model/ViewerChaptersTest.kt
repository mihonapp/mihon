package eu.kanade.tachiyomi.ui.reader.model

import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter

class ViewerChaptersTest {

    @Test
    fun `moving the viewport keeps every joined chapter loaded`() {
        val strip = (1L..5L).map { id ->
            ReaderChapter(Chapter.create().copy(id = id, chapterNumber = id.toDouble())).apply {
                state = ReaderChapter.State.Loaded(emptyList())
            }
        }
        val aroundMiddle = ViewerChapters(
            currChapter = strip[2],
            prevChapter = strip[1],
            nextChapter = strip[3],
            joinedChapters = strip,
        )
        val aroundStart = ViewerChapters(
            currChapter = strip[0],
            prevChapter = null,
            nextChapter = strip[1],
            joinedChapters = strip,
        )

        aroundMiddle.ref()
        aroundStart.ref()
        aroundMiddle.unref()

        strip.forEach { chapter ->
            chapter.state.shouldBeInstanceOf<ReaderChapter.State.Loaded>()
        }

        aroundStart.unref()

        strip.forEach { chapter ->
            chapter.state shouldBe ReaderChapter.State.Wait
        }
    }
}
