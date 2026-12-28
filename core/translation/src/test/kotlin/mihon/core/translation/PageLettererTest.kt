package mihon.core.translation

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class PageLettererTest {

    @Test
    fun `marks are told apart from what reaches the edge`() {
        val drawing = """
            ......#
            .##...#
            .##..#.
            ....#..
            .#..#..
            ....#..
        """.trimIndent().lines()
        val mask = drawing.joinToString("").map { it == '#' }.toBooleanArray()

        val enclosed = findEnclosed(mask, width = 7)

        enclosed.toList().chunked(7).map { row -> row.joinToString("") { if (it) "#" else "." } } shouldBe listOf(
            ".......",
            ".##....",
            ".##....",
            ".......",
            ".#.....",
            ".......",
        )
    }
}
