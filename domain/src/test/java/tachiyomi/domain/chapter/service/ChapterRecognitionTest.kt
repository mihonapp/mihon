package tachiyomi.domain.chapter.service

import io.kotest.matchers.shouldBe
import mihon.core.common.MangaOrdinal
import mihon.core.common.MangaOrdinal.Companion.Unknown
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import tachiyomi.domain.chapter.model.Chapter

@Execution(ExecutionMode.CONCURRENT)
class ChapterRecognitionTest {

    @Test
    fun `Basic Ch prefix`() {
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4: Misrepresentation" to (MangaOrdinal("1") to MangaOrdinal("4")),
        )
    }

    @Test
    fun `Basic Ch prefix with space after period`() {
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol. 1 Ch. 4: Misrepresentation" to (MangaOrdinal("1") to MangaOrdinal("4")),
        )
    }

    @Test
    fun `Basic Ch prefix with decimal`() {
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4.1: Misrepresentation" to (MangaOrdinal("1") to MangaOrdinal("4", "1")),
        )
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4.4: Misrepresentation" to (MangaOrdinal("1") to MangaOrdinal("4", "4")),
        )
    }

    @Test
    fun `Basic Ch prefix with alpha postfix`() {
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4.a: Misrepresentation" to (MangaOrdinal("1") to MangaOrdinal("4", part = 'a')),
        )
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4.b: Misrepresentation" to (MangaOrdinal("1") to MangaOrdinal("4", part = 'b')),
        )
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch.4.extra: Misrepresentation" to (MangaOrdinal("1") to MangaOrdinal("4", "99")),
        )
    }

    @Test
    fun `Name containing one number`() {
        assertNumbers("Bleach", "Bleach 567 Down With Snowwhite" to (null to MangaOrdinal("567")))
    }

    @Test
    fun `Name containing one number and decimal`() {
        assertNumbers("Bleach", "Bleach 567.1 Down With Snowwhite" to (null to MangaOrdinal("567", "1")))
        assertNumbers("Bleach", "Bleach 567.4 Down With Snowwhite" to (null to MangaOrdinal("567", "4")))
    }

    @Test
    fun `Name containing one number and alpha`() {
        assertNumbers("Bleach", "Bleach 567.a Down With Snowwhite" to (null to MangaOrdinal("567", part = 'a')))
        assertNumbers("Bleach", "Bleach 567.b Down With Snowwhite" to (null to MangaOrdinal("567", part = 'b')))
        assertNumbers("Bleach", "Bleach 567.extra Down With Snowwhite" to (null to MangaOrdinal("567", "99")))
    }

    @Test
    fun `Chapter containing manga title and number`() {
        assertNumbers("Solanin", "Solanin 028 Vol. 2" to (MangaOrdinal("2") to MangaOrdinal("28")))
    }

    @Test
    fun `Chapter containing manga title and number decimal`() {
        assertNumbers("Solanin", "Solanin 028.1 Vol. 2" to (MangaOrdinal("2") to MangaOrdinal("28", "1")))
        assertNumbers("Solanin", "Solanin 028.4 Vol. 2" to (MangaOrdinal("2") to MangaOrdinal("28", "4")))
    }

    @Test
    fun `Chapter containing manga title and number alpha`() {
        assertNumbers("Solanin", "Solanin 028.a Vol. 2" to (MangaOrdinal("2") to MangaOrdinal("28", part = 'a')))
        assertNumbers("Solanin", "Solanin 028.b Vol. 2" to (MangaOrdinal("2") to MangaOrdinal("28", part = 'b')))
        assertNumbers("Solanin", "Solanin 028.extra Vol. 2" to (MangaOrdinal("2") to MangaOrdinal("28", "99")))
    }

    @Test
    fun `Extreme case`() {
        assertNumbers("Onepunch-Man", "Onepunch-Man Punch Ver002 028" to (null to MangaOrdinal("28")))
    }

    @Test
    fun `Extreme case with decimal`() {
        assertNumbers("Onepunch-Man", "Onepunch-Man Punch Ver002 028.1" to (null to MangaOrdinal("28", "1")))
        assertNumbers("Onepunch-Man", "Onepunch-Man Punch Ver002 028.4" to (null to MangaOrdinal("28", "4")))
    }

    @Test
    fun `Extreme case with alpha`() {
        assertNumbers("Onepunch-Man", "Onepunch-Man Punch Ver002 028.a" to (null to MangaOrdinal("28", part = 'a')))
        assertNumbers("Onepunch-Man", "Onepunch-Man Punch Ver002 028.b" to (null to MangaOrdinal("28", part = 'b')))
        assertNumbers("Onepunch-Man", "Onepunch-Man Punch Ver002 028.extra" to (null to MangaOrdinal("28", "99")))
    }

    @Test
    fun `Chapter containing dot v2`() {
        assertNumbers("random", "Vol.1 Ch.5v.2: Alones" to (MangaOrdinal("1") to MangaOrdinal("5")))
    }

    @Test
    fun `Number in manga title`() {
        assertNumbers("Ayame 14", "Ayame 14 1 - The summer of 14" to (null to MangaOrdinal("1")))
    }

    @Test
    fun `Space between ch x`() {
        assertNumbers(
            "Mokushiroku Alice",
            "Mokushiroku Alice Vol.1 Ch. 4: Misrepresentation" to (MangaOrdinal("1") to MangaOrdinal("4")),
        )
    }

    @Test
    fun `Chapter title with ch substring`() {
        assertNumbers(
            "Ayame 14",
            "Vol.1 Ch.1: March 25 (First Day Cohabiting)" to (MangaOrdinal("1") to MangaOrdinal("1")),
        )
    }

    @Test
    fun `Chapter containing multiple zeros`() {
        assertNumbers("random", "Vol.001 Ch.003: Kaguya Doesn't Know Much" to (MangaOrdinal("1") to MangaOrdinal("3")))
    }

    @Test
    fun `Chapter with version before number`() {
        assertNumbers(
            "Onepunch-Man",
            "Onepunch-Man Punch Ver002 086 : Creeping Darkness [3]" to (null to MangaOrdinal("86")),
        )
    }

    @Test
    fun `Version attached to chapter number`() {
        assertNumbers("Ansatsu Kyoushitsu", "Ansatsu Kyoushitsu 011v002: Assembly Time" to (null to MangaOrdinal("11")))
    }

    /**
     * Case where the chapter title contains the chapter
     * But wait it's not actual the chapter number.
     */
    @Test
    fun `Number after manga title with chapter in chapter title case`() {
        assertNumbers("Tokyo ESP", "Tokyo ESP 027: Part 002: Chapter 001" to (null to MangaOrdinal("27", part = 'b')))
    }

    /**
     * Case where the chapter title contains the unwanted tag
     * But follow by chapter number.
     */
    @Test
    fun `Number after unwanted tag`() {
        assertNumbers("One-punch Man", "Mag Version 195.5" to (null to MangaOrdinal("195", "5")))
    }

    @Test
    fun `Unparseable chapter`() {
        assertNumbers("random", "Foo" to (null to null))
    }

    @Test
    fun `Chapter with time in title`() {
        assertNumbers("random", "Fairy Tail 404: 00:00" to (null to MangaOrdinal("404")))
    }

    @Test
    fun `Chapter with alpha without dot`() {
        assertNumbers("random", "Asu No Yoichi 19a" to (null to MangaOrdinal("19", part = 'a')))
    }

    @Test
    fun `Chapter title containing extra and vol`() {
        assertNumbers("Fairy Tail", "Fairy Tail 404.extravol002" to (null to MangaOrdinal("404", "99")))
        assertNumbers("Fairy Tail", "Fairy Tail 404 extravol002" to (null to MangaOrdinal("404", "99")))
    }

    @Test
    fun `Chapter title containing omake (japanese extra) and vol`() {
        assertNumbers("Fairy Tail", "Fairy Tail 404.omakevol002" to (null to MangaOrdinal("404", "98")))
        assertNumbers("Fairy Tail", "Fairy Tail 404 omakevol002" to (null to MangaOrdinal("404", "98")))
    }

    @Test
    fun `Chapter title containing special and vol`() {
        assertNumbers("Fairy Tail", "Fairy Tail 404.specialvol002" to (null to MangaOrdinal("404", "97")))
        assertNumbers("Fairy Tail", "Fairy Tail 404 specialvol002" to (null to MangaOrdinal("404", "97")))
    }

    @Test
    fun `Chapter title containing commas`() {
        assertNumbers("One Piece", "One Piece 300,a" to (null to MangaOrdinal("300", part = 'a')))
        assertNumbers("One Piece", "One Piece Ch,123,extra" to (null to MangaOrdinal("123", "99")))
        assertNumbers("One Piece", "One Piece the sunny, goes swimming 024,005" to (null to MangaOrdinal("24", "005")))
    }

    @Test
    fun `Chapter title containing hyphens`() {
        assertNumbers("Solo Leveling", "ch 122-a" to (null to MangaOrdinal("122", part = 'a')))
        assertNumbers("Solo Leveling", "Solo Leveling Ch.123-extra" to (null to MangaOrdinal("123", "99")))
        assertNumbers("Solo Leveling", "Solo Leveling, 024-005" to (null to MangaOrdinal("24", "005")))
        assertNumbers("Solo Leveling", "Ch.191-200 Read Online" to (null to MangaOrdinal("191", "200")))
    }

    @Test
    fun `Chapters containing season`() {
        assertNumbers("D.I.C.E", "D.I.C.E[Season 001] Ep. 007" to (MangaOrdinal("1") to MangaOrdinal("7")))
    }

    @Test
    fun `Chapters in format sx - chapter xx`() {
        assertNumbers("The Gamer", "S3 - Chapter 20" to (MangaOrdinal("3") to MangaOrdinal("20")))
    }

    @Test
    fun `Chapters ending with s`() {
        assertNumbers("One Outs", "One Outs 001" to (null to MangaOrdinal("1")))
    }

    @Test
    fun `Chapters containing ordinals`() {
        val mangaTitle = "The Sister of the Woods with a Thousand Young"

        assertNumbers(mangaTitle, "The 1st Night" to (null to MangaOrdinal("1")))
        assertNumbers(mangaTitle, "The 2nd Night" to (null to MangaOrdinal("2")))
        assertNumbers(mangaTitle, "The 3rd Night" to (null to MangaOrdinal("3")))
        assertNumbers(mangaTitle, "The 4th Night" to (null to MangaOrdinal("4")))
    }

    @Test
    fun `Parts are letters`() {
        assertNumbers("Chapter 1.5 Part I" to (null to MangaOrdinal("1", "5", 'a')))
        assertNumbers("Chapter 1.5 Part II" to (null to MangaOrdinal("1", "5", 'b')))
        assertNumbers("Chapter 12 Part 3" to (null to MangaOrdinal("12", part = 'c')))
        assertNumbers("Vol.2 Chapter 7 - Part IV" to (MangaOrdinal("2") to MangaOrdinal("7", part = 'd')))
        assertNumbers("Part 3" to (null to MangaOrdinal("3")))
    }

    @Test
    fun `Numbers are turned into doubles`() {
        MangaOrdinal.parse("12").value shouldBe 12.0
        MangaOrdinal.parse("10.5").value shouldBe 10.5
        MangaOrdinal.parse("19a").value shouldBe 19.1
        MangaOrdinal.parse("19i").value shouldBe 19.9
        MangaOrdinal.parse("1.5a").value shouldBe 1.5
        MangaOrdinal.parse("-2").value shouldBe -2.0
    }

    @Test
    fun `Volume is not taken as the chapter number`() {
        assertNumbers("Mokushiroku Alice", "Mokushiroku Alice Vol.3" to (MangaOrdinal("3") to null))
        assertNumbers("Mokushiroku Alice", "Vol.3 12" to (MangaOrdinal("3") to MangaOrdinal("12")))
    }

    @Test
    fun `Seasons are volumes`() {
        assertNumbers("Vol-3 Chapter 2" to (MangaOrdinal("3") to MangaOrdinal("2")))
        assertNumbers("Mob's 100" to (null to MangaOrdinal("100")))
    }

    @Test
    fun `Volumes are only taken from the name`() {
        assertNumbers(
            "Vol.2 Ch.5" to (MangaOrdinal("2") to MangaOrdinal("5")),
            "Ch.4" to (null to MangaOrdinal("4")),
            "Vol.2 Ch.3" to (MangaOrdinal("2") to MangaOrdinal("3")),
        )
    }

    @Test
    fun `Numbers every similar name shares are ignored`() {
        assertNumbers(
            "Group 2 Chapter 387" to (null to MangaOrdinal("387")),
            "Group 2 Chapter 386" to (null to MangaOrdinal("386")),
            "Group 2 Chapter 385" to (null to MangaOrdinal("385")),
        )
    }

    @Test
    fun `Shared numbers after a chapter prefix are kept`() {
        assertNumbers(
            "Chapter 5 Part 3" to (null to MangaOrdinal("5", part = 'c')),
            "Chapter 5 Part 2" to (null to MangaOrdinal("5", part = 'b')),
            "Chapter 5 Part 1" to (null to MangaOrdinal("5", part = 'a')),
        )
    }

    @Test
    fun `Chapters without a number fill the missing whole numbers`() {
        assertNumbers(
            "Chapter 4" to (null to MangaOrdinal("4")),
            "The Return" to (null to MangaOrdinal("3")),
            "Chapter 2" to (null to MangaOrdinal("2")),
        )
        assertNumbers(
            "Chapter 5" to (null to MangaOrdinal("5")),
            "Rain" to (null to MangaOrdinal("4")),
            "Snow" to (null to MangaOrdinal("3")),
            "Chapter 2" to (null to MangaOrdinal("2")),
        )
    }

    @Test
    fun `Chapters without a number go between the chapters around them`() {
        assertNumbers(
            "Chapter 11" to (null to MangaOrdinal("11")),
            "Bonus: Beach Episode" to (null to MangaOrdinal("10", "5")),
            "Chapter 10" to (null to MangaOrdinal("10")),
        )
        assertNumbers(
            "Chapter 13" to (null to MangaOrdinal("13")),
            "Intermission" to (null to MangaOrdinal("10", "5")),
            "Chapter 10" to (null to MangaOrdinal("10")),
        )
        assertNumbers(
            "Chapter 12 Part 10" to (null to MangaOrdinal("12", part = 'j')),
            "Intermission" to (null to MangaOrdinal("10", "5")),
            "Chapter 10" to (null to MangaOrdinal("10")),
        )
        assertNumbers(
            "Chapter 11" to (null to MangaOrdinal("11")),
            "Rain" to (null to MangaOrdinal("10", "6")),
            "Snow" to (null to MangaOrdinal("10", "5")),
            "Chapter 10" to (null to MangaOrdinal("10")),
        )
        assertNumbers(
            "Chapter 4" to (null to MangaOrdinal("4")),
            "Side Story" to (null to MangaOrdinal("2", "5")),
            "Chapter 2" to (null to MangaOrdinal("2")),
        )
        assertNumbers(
            "Chapter 3" to (null to MangaOrdinal("3")),
            "Extra" to (null to MangaOrdinal("2", "6")),
            "Chapter 2.5" to (null to MangaOrdinal("2", "5")),
        )
        assertNumbers(
            "Chapter 3" to (null to MangaOrdinal("3")),
            "Extra" to (null to MangaOrdinal("2", "10")),
            "Chapter 2.9" to (null to MangaOrdinal("2", "9")),
        )
        assertNumbers(
            "Chapter 10.6" to (null to MangaOrdinal("10", "6")),
            "Extra" to (null to MangaOrdinal("10", "5", 'a')),
            "Chapter 10.5" to (null to MangaOrdinal("10", "5")),
        )
        assertNumbers(
            "Chapter 26.5" to (null to MangaOrdinal("26", "5")),
            "Extra" to (null to MangaOrdinal("26", part = 'a')),
            "Chapter 26" to (null to MangaOrdinal("26")),
        )
        assertNumbers(
            "Chapter 1.10" to (null to MangaOrdinal("1", "10")),
            "Extra" to (null to MangaOrdinal("1", "9", 'a')),
            "Chapter 1.9" to (null to MangaOrdinal("1", "9")),
        )
        assertNumbers(
            "Chapter 11" to (null to MangaOrdinal("11")),
            "Bonus G" to (null to MangaOrdinal("10", "11")),
            "Bonus F" to (null to MangaOrdinal("10", "10")),
            "Bonus E" to (null to MangaOrdinal("10", "9")),
            "Bonus D" to (null to MangaOrdinal("10", "8")),
            "Bonus C" to (null to MangaOrdinal("10", "7")),
            "Bonus B" to (null to MangaOrdinal("10", "6")),
            "Bonus A" to (null to MangaOrdinal("10", "5")),
            "Chapter 10" to (null to MangaOrdinal("10")),
        )
    }

    @Test
    fun `Chapters without a number at the ends`() {
        assertNumbers(
            "Afterword" to (null to MangaOrdinal("100", "5")),
            "Chapter 100" to (null to MangaOrdinal("100")),
        )
        assertNumbers(
            "Afterword" to (null to MangaOrdinal("11", "16")),
            "Chapter 11.15" to (null to MangaOrdinal("11", "15")),
        )
        assertNumbers(
            "Hiatus Announcement" to (null to null),
            "Chapter 100" to (null to MangaOrdinal("100")),
        )
        assertNumbers(
            "Chapter 1" to (null to MangaOrdinal("1")),
            "Prologue" to (null to MangaOrdinal("0")),
        )
        assertNumbers(
            "Chapter 1" to (null to MangaOrdinal("1")),
            "Character Profiles" to (null to null),
        )
    }

    @Test
    fun `A prologue before chapters in volumes is in volume 0`() {
        assertNumbers(
            "Vol.1 Ch.1" to (MangaOrdinal("1") to MangaOrdinal("1")),
            "Prologue" to (MangaOrdinal("0") to MangaOrdinal("0")),
        )
        assertNumbers(
            "Vol.1 Ch.1" to (MangaOrdinal("1") to MangaOrdinal("1")),
            "Vol.2 Prologue" to (MangaOrdinal("2") to MangaOrdinal("0")),
        )
    }

    @Test
    fun `Chapters without a number are only numbered within a volume`() {
        assertNumbers(
            "Vol.1 Ch.3" to (MangaOrdinal("1") to MangaOrdinal("3")),
            "Rain" to (null to MangaOrdinal("2")),
            "Vol.1 Ch.1" to (MangaOrdinal("1") to MangaOrdinal("1")),
        )
        assertNumbers(
            "Vol.2 Ch.3" to (MangaOrdinal("2") to MangaOrdinal("3")),
            "Rain" to (null to null),
            "Vol.1 Ch.1" to (MangaOrdinal("1") to MangaOrdinal("1")),
        )
        assertNumbers(
            "Vol.2 Ch.3" to (MangaOrdinal("2") to MangaOrdinal("3")),
            "Vol.2 Rain" to (MangaOrdinal("2") to null),
            "Ch.1" to (null to MangaOrdinal("1")),
        )
        assertNumbers(
            "Vol.2 Ch.3" to (MangaOrdinal("2") to MangaOrdinal("3")),
            "Vol.1 Rain" to (MangaOrdinal("1") to null),
            "Vol.2 Ch.1" to (MangaOrdinal("2") to MangaOrdinal("1")),
        )
        assertNumbers(
            "Extra" to (null to MangaOrdinal("10", "5")),
            "Vol.2 Ch.10" to (MangaOrdinal("2") to MangaOrdinal("10")),
        )
        assertNumbers(
            "Vol.2 Extra" to (MangaOrdinal("2") to MangaOrdinal("10", "5")),
            "Vol.2 Ch.10" to (MangaOrdinal("2") to MangaOrdinal("10")),
        )
        assertNumbers(
            "Vol.3 Extra" to (MangaOrdinal("3") to null),
            "Vol.2 Ch.10" to (MangaOrdinal("2") to MangaOrdinal("10")),
        )
    }

    @Test
    fun `Numbers from the source are kept`() {
        val chapters = listOf(
            Chapter.create().copy(name = "Vol.1 Chapter 3", volume = Unknown, number = MangaOrdinal("7")),
            Chapter.create().copy(name = "Chapter 2", volume = Unknown, number = Unknown),
            Chapter.create().copy(name = "Chapter 1", volume = MangaOrdinal("-1"), number = MangaOrdinal("-1")),
        )

        ChapterRecognition.parseChapterNumbers("", chapters).map { it.volume to it.number } shouldBe listOf(
            MangaOrdinal("1") to MangaOrdinal("7"),
            null to MangaOrdinal("2"),
            MangaOrdinal("-1") to MangaOrdinal("-1"),
        )
    }

    @Test
    fun `Unnumbered chapters from the source do not fill adjacent gaps`() {
        val chapters = listOf(
            Chapter.create().copy(name = "Chapter 5", volume = null, number = MangaOrdinal("5")),
            Chapter.create().copy(name = "Oneshot", volume = null, number = null),
            Chapter.create().copy(name = "Untitled", volume = null, number = Unknown),
            Chapter.create().copy(name = "Chapter 2", volume = null, number = MangaOrdinal("2")),
        )

        ChapterRecognition.parseChapterNumbers("", chapters).map { it.number } shouldBe listOf(
            MangaOrdinal("5"),
            null,
            null,
            MangaOrdinal("2"),
        )
    }

    private fun assertNumbers(vararg expected: Pair<String, Pair<MangaOrdinal?, MangaOrdinal?>>) {
        assertNumbers("", *expected)
    }

    /**
     * Asserts the numbers recognized for chapters with the given names, listed from the most to the least recent.
     */
    private fun assertNumbers(mangaTitle: String, vararg expected: Pair<String, Pair<MangaOrdinal?, MangaOrdinal?>>) {
        val chapters = expected.map { (name, _) ->
            Chapter.create().copy(name = name, volume = Unknown, number = Unknown)
        }
        ChapterRecognition.parseChapterNumbers(mangaTitle, chapters)
            .map { it.volume to it.number } shouldBe expected.map { it.second }
    }
}
