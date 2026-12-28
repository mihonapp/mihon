package mihon.core.translation

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class DialogueTextTest {

    @Test
    fun `lines are joined the way the language is written`() {
        prepareForTranslation(listOf("目の見えない", "閉じ眼が…"), Language.Japanese) shouldBe "目の見えない閉じ眼が…"
        prepareForTranslation(listOf("나를 대회", "장소까지"), Language.Korean) shouldBe "나를 대회 장소까지"
    }

    @Test
    fun `drawn-out sounds are shortened`() {
        prepareForTranslation(listOf("うおおおおお!!!!"), Language.Japanese) shouldBe "うおお!!"
        prepareForTranslation(listOf("すごーーーい..."), Language.Japanese) shouldBe "すごーい…"
    }

    @Test
    fun `numbers keep their repeated digits`() {
        prepareForTranslation(listOf("1000円"), Language.Japanese) shouldBe "1000円"
    }

    @Test
    fun `only text in a translated language is translatable`() {
        "ここか".isTranslatable() shouldBe true
        "안 돼!".isTranslatable() shouldBe true
        "你好".isTranslatable() shouldBe true
        "!!!".isTranslatable() shouldBe false
        "Hit".isTranslatable() shouldBe false
        "".isTranslatable() shouldBe false
    }

    @Test
    fun `lettering is in capitals without what the model repeats`() {
        letteringFor("oh, oh, oh, oh, oh") shouldBe "OH, OH"
        letteringFor("Ahhhhhhhhhh") shouldBe "AHHH"
        letteringFor("It won't float!!") shouldBe "IT WON'T FLOAT!!"
    }

    @Test
    fun `punctuation alone has no lettering`() {
        letteringFor("!?") shouldBe null
        letteringFor("...") shouldBe null
    }

    @Test
    fun `characters are read once while they last and again after a gap`() {
        val classes = listOf(0, 1, 1, 0, 1, 2, 3)
        val scores = classes.flatMap { best -> List(4) { if (it == best) 0.8f else 0f } }.toFloatArray()

        readCharacters(scores, classCount = 4, characters = listOf("あ", "い")).text shouldBe "ああい "
    }

    @Test
    fun `quoted characters are read from a config`() {
        val config = "PostProcess:\n  character_dict:\n  - 가\n  - '!'\n  - ''''\n  - '\"'\n  - a\n"

        readCharacterDictionary(config) shouldContainExactly listOf("가", "!", "'", "\"", "a")
    }
}
