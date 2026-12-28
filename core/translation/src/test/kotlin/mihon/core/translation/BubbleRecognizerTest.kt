package mihon.core.translation

import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class BubbleRecognizerTest {

    @Test
    fun `a bubble keeps its shape in the input`() {
        val size = bubbleInputSize(width = 100, height = 200)

        size.width % 16 shouldBe 0
        size.height % 16 shouldBe 0
        (size.width / 16) * (size.height / 16) shouldBeLessThanOrEqual 256
        size.contentHeight.toDouble() / size.contentWidth shouldBeCloseTo 2.0
    }

    @Test
    fun `combined marks follow the characters of the vocabulary`() {
        val characters = readBubbleCharacters("""{"characters": ["あ", "い"]}""")

        characters[1] shouldBe "い"
        characters[6817] shouldBe ""
        characters[6818] shouldBe "!!"
        characters[6821] shouldBe "??"
        characters[6822] shouldBe "!!!"
        characters.size shouldBe 6830
    }

    private infix fun Double.shouldBeCloseTo(expected: Double) {
        (kotlin.math.abs(this - expected) < 0.05) shouldBe true
    }

    @Test
    fun `areas as large as a page fit in the input`() {
        for (width in 1..4000 step 37) {
            for (height in 1..4000 step 41) {
                val size = bubbleInputSize(width, height)
                (size.width / 16 * (size.height / 16)) shouldBeInRange 1..256
            }
        }
    }
}
