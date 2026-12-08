package mihon.desktop.ui.manga

import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class ChapterJumpVisibilityTest {

    @Test
    fun `hides both shortcuts when there are no chapters`() {
        val state = chapterJumpVisibility(
            hasChapters = false,
            firstVisibleItemIndex = 10,
            firstVisibleItemScrollOffset = 50,
            firstChapterItemIndex = 4,
            canScrollForward = true,
        )

        state.showJumpToStart.shouldBeFalse()
        state.showJumpToEnd.shouldBeFalse()
    }

    @Test
    fun `shows only end shortcut when already at the beginning of a long list`() {
        val state = chapterJumpVisibility(
            hasChapters = true,
            firstVisibleItemIndex = 3,
            firstVisibleItemScrollOffset = 0,
            firstChapterItemIndex = 4,
            canScrollForward = true,
        )

        state.showJumpToStart.shouldBeFalse()
        state.showJumpToEnd.shouldBeTrue()
    }

    @Test
    fun `shows both shortcuts when scrolled to the middle`() {
        val state = chapterJumpVisibility(
            hasChapters = true,
            firstVisibleItemIndex = 20,
            firstVisibleItemScrollOffset = 0,
            firstChapterItemIndex = 4,
            canScrollForward = true,
        )

        state.showJumpToStart.shouldBeTrue()
        state.showJumpToEnd.shouldBeTrue()
    }

    @Test
    fun `shows only start shortcut when already at the end`() {
        val state = chapterJumpVisibility(
            hasChapters = true,
            firstVisibleItemIndex = 80,
            firstVisibleItemScrollOffset = 0,
            firstChapterItemIndex = 4,
            canScrollForward = false,
        )

        state.showJumpToStart.shouldBeTrue()
        state.showJumpToEnd.shouldBeFalse()
    }

    @Test
    fun `fast scroll snaps close to target when far away and animates directly when near`() {
        computeFastScrollSnapIndex(currentIndex = 400, targetIndex = 3, maxAnimatedItems = 6) shouldBe 9
        computeFastScrollSnapIndex(currentIndex = 3, targetIndex = 400, maxAnimatedItems = 6) shouldBe 394
        computeFastScrollSnapIndex(currentIndex = 8, targetIndex = 3, maxAnimatedItems = 6) shouldBe null
    }

    @Test
    fun `resolveCurrentScrollIndex ignores pinned sticky header index`() {
        resolveCurrentScrollIndex(
            visibleIndices = listOf(3, 390, 391, 392),
            stickyHeaderIndex = 3,
            fallbackIndex = 3,
        ) shouldBe 390
    }
}
