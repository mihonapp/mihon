package mihon.feature.comments

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CommentMatcherTest {

    @Test
    fun `takes a title as the same whatever its case and punctuation`() {
        CommentMatcher.sameTitle("Damn Reincarnation", "damn reincarnation") shouldBe true
        CommentMatcher.sameTitle("Re:Zero - Starting Life", "Re Zero: Starting Life!") shouldBe true
    }

    @Test
    fun `does not take a sequel or a blank title as the same`() {
        CommentMatcher.sameTitle("Solo Leveling", "Solo Leveling 2") shouldBe false
        CommentMatcher.sameTitle("!!!", "???") shouldBe false
    }
}
