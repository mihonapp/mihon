package mihon.core.common

import io.kotest.matchers.collections.shouldBeStrictlyIncreasing
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

class MangaOrdinalTest {

    @ParameterizedTest
    @ValueSource(
        strings = [
            "-100000, -99999, -10, -2, -1.5, -1, -0.5, 0, 1",
            "1, 1a, 1b, 1.1, 1.1a, 1.9, 1.10, 1.11, 2, 10",
            "1, 1.001, 1.01, 1.05, 1.05a, 1.1, 1.4, 1.5",
            "9, 99999, 100000, 20261231, 9999999999, 10000000000, 20261231001",
            "1.99999, 1.100000, 1.9999999999, 1.10000000000, 2",
        ],
    )
    fun `numbers are sorted by sign, whole number, decimals and part`(numbers: String) {
        val sorted = numbers.split(", ").map(MangaOrdinal::parse)

        sorted.shouldBeStrictlyIncreasing()
        sorted.shuffled().sorted() shouldContainExactly sorted
    }

    @ParameterizedTest
    @CsvSource(
        "007, 7",
        "1.0, 1",
        "1.10, 1.10",
        "1.05a, 1.05a",
        "-1, -1",
        "-0, 0",
        "-0.0, 0",
        "-0.5, -0.5",
    )
    fun `text is read without extra zeros and written back`(text: String, expected: String) {
        MangaOrdinal.parse(text).toString() shouldBe expected
        MangaOrdinal.parse(expected) shouldBe MangaOrdinal.parse(text)
    }

    @ParameterizedTest
    @ValueSource(strings = ["nan", "", "-", "1.", ".5", "1ab", "1,5"])
    fun `other text is unknown`(text: String) {
        val number = MangaOrdinal.parse(text)

        number.isKnown shouldBe false
        number.value.isNaN() shouldBe true
    }

    @ParameterizedTest
    @CsvSource("10.0, 10", "10.5, 10.5", "10.1, 10.1", "0.3333333, 0.333", "-1.5, -1.5", "-0.0, 0", "-0.0001, 0")
    fun `a double is written with up to three decimals`(value: Double, expected: String) {
        MangaOrdinal.of(value) shouldBe MangaOrdinal.parse(expected)
    }

    @ParameterizedTest
    @CsvSource("10, 10.0", "1.10, 1.1", "1.05, 1.05", "-1.5, -1.5", "1a, 1.1", "1i, 1.9", "1j, 1.0", "1.5b, 1.5")
    fun `the value reads the decimals as a fraction`(text: String, expected: Double) {
        MangaOrdinal.parse(text).value shouldBe expected
    }

    @Test
    fun `zeros at the end of the decimals make another number`() {
        MangaOrdinal.parse("1.1") shouldNotBe MangaOrdinal.parse("1.10")
    }
}
