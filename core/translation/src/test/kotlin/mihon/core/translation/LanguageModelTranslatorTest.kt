package mihon.core.translation

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class LanguageModelTranslatorTest {

    @Test
    fun `the opening has a line for each text`() {
        openingFor(listOf("おはよう!", "「うん」"))
            .substringAfter("context<|plamo:msg|>")
            .substringBefore("<|") shouldBe "おはよう!\n「うん」"
    }

    @Test
    fun `groups are even and keep the order`() {
        inEvenGroups((1..5).toList(), maxSize = 4) shouldBe listOf(listOf(1, 2), listOf(3, 4, 5))
        inEvenGroups((1..8).toList(), maxSize = 4) shouldBe listOf(listOf(1, 2, 3, 4), listOf(5, 6, 7, 8))
        inEvenGroups(emptyList<Int>(), maxSize = 4) shouldBe emptyList()
    }
}
