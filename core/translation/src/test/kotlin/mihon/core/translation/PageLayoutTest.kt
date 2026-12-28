package mihon.core.translation

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PageLayoutTest {

    private val page = Box(0, 0, 1000, 1500)

    @Test
    fun `a page is looked at whole`() {
        pageTiles(1000, 1500) shouldContainExactly listOf(page)
    }

    @Test
    fun `tiles cover a long strip to its end and overlap`() {
        val tiles = pageTiles(800, 10_000)

        tiles.first().top shouldBe 0
        tiles.last().bottom shouldBe 10_000
        tiles.zipWithNext { tile, next -> tile.bottom - next.top >= tile.height / 5 }.all { it } shouldBe true
    }

    @Test
    fun `tiles cover a double page to its end`() {
        val tiles = pageTiles(2000, 1400)

        tiles shouldHaveSize 2
        tiles.first().left shouldBe 0
        tiles.last().right shouldBe 2000
        tiles.all { it.height == 1400 } shouldBe true
    }

    @Test
    fun `a line cut off by a tile is dropped for the whole one`() {
        val whole = Box(100, 100, 130, 400)
        val cutOff = Box(100, 300, 130, 400)

        mergeOverlappingLines(listOf(cutOff, whole)) shouldContainExactly listOf(whole)
    }

    @Test
    fun `columns are read from right to left and rows from the top`() {
        val columns = listOf(Box(10, 10, 40, 300), Box(90, 12, 120, 200), Box(50, 11, 80, 250))
        val rows = listOf(Box(10, 90, 300, 120), Box(10, 10, 280, 40), Box(10, 50, 290, 80))
        val bubble = DetectedArea(Box(0, 0, 320, 320), DetectedArea.Kind.Bubble, 1f)

        groupLines(columns, listOf(bubble), page).single().lines.map { it.left } shouldContainExactly listOf(90, 50, 10)
        groupLines(rows, listOf(bubble), page).single().lines.map { it.top } shouldContainExactly listOf(10, 50, 90)
    }

    @Test
    fun `furigana are kept apart from the text`() {
        val text = Box(50, 10, 80, 300)
        val furigana = Box(82, 40, 92, 90)
        val area = DetectedArea(Box(40, 0, 100, 310), DetectedArea.Kind.TextInBubble, 1f)

        val block = groupLines(listOf(text, furigana), listOf(area), page).single()

        block.lines shouldContainExactly listOf(text)
        block.furigana shouldContainExactly listOf(furigana)
    }

    @Test
    fun `text outside every area is left alone`() {
        val area = DetectedArea(Box(0, 0, 100, 100), DetectedArea.Kind.TextInBubble, 1f)

        groupLines(listOf(Box(500, 500, 530, 700)), listOf(area), page) shouldHaveSize 0
    }

    @Test
    fun `two texts in one bubble stay apart and the bubble bounds both`() {
        val bubble = DetectedArea(Box(0, 0, 400, 400), DetectedArea.Kind.Bubble, 1f)
        val first = DetectedArea(Box(10, 10, 100, 200), DetectedArea.Kind.TextInBubble, 1f)
        val second = DetectedArea(Box(250, 200, 390, 390), DetectedArea.Kind.TextInBubble, 1f)

        val blocks = groupLines(
            listOf(Box(40, 20, 70, 180), Box(300, 220, 330, 380)),
            listOf(bubble, first, second),
            page,
        )

        blocks.map { it.bounds } shouldContainExactly listOf(bubble.box, bubble.box)
    }

    @Test
    fun `lines are found around likely pixels and grown to their full size`() {
        val width = 64
        val probabilities = FloatArray(width * 64)
        for (y in 20..<24) for (x in 10..<50) probabilities[y * width + x] = 0.9f

        findTextLines(probabilities, width, 64) shouldContainExactly listOf(Box(7, 17, 53, 27))
    }

    @Test
    fun `blocks are read by row from the side the language starts on`() {
        val left = blockAt(Box(100, 100, 300, 400))
        val right = blockAt(Box(600, 150, 800, 450))
        val below = blockAt(Box(600, 900, 800, 1200))
        val blocks = listOf(below, left, right)

        inPageOrder(blocks, page, isRightToLeft = true) shouldContainExactly listOf(right, left, below)
        inPageOrder(blocks, page, isRightToLeft = false) shouldContainExactly listOf(left, right, below)
    }

    @Test
    fun `the right page of a Japanese double page is read first`() {
        val right = blockAt(Box(1200, 100, 1400, 400))
        val belowRight = blockAt(Box(1200, 900, 1400, 1200))
        val left = blockAt(Box(600, 100, 800, 400))
        val blocks = listOf(left, belowRight, right)

        inPageOrder(blocks, Box(0, 0, 2000, 1400), isRightToLeft = true) shouldContainExactly
            listOf(right, belowRight, left)
    }

    private fun blockAt(box: Box) = TextBlock(listOf(box), furigana = emptyList(), bounds = box, areaInBubble = null)
}
