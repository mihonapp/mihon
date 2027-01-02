package tachiyomi.domain.chapter.service

import mihon.core.common.MangaOrdinal
import tachiyomi.domain.chapter.model.Chapter

/**
 * Recognizes the volume and chapter number of chapters from their names.
 *
 * Each name is first read on its own: the volume or season is taken out, a part becomes the letter of a sub-chapter,
 * and the chapter number is the number after "ch." or else the first one left. Reading the whole chapter list then
 * fills in what single names don't tell, see [parseChapterNumbers].
 *
 * -R> = regex conversion.
 */
object ChapterRecognition {

    /**
     * A number with optional decimals and a trailing word or letter, e.g. 12, 12.5, 12a, 12.extra
     */
    private const val NUMBER_PATTERN = """([0-9]+)(\.[0-9]+)?(\.?[a-z]+)?"""

    /**
     * Example: Mokushiroku Alice Vol.1 Ch. 4: Misrepresentation -R> 4
     */
    private val basic = Regex("""(?<=ch\.) *$NUMBER_PATTERN""")

    /**
     * Example: Bleach 567: Down With Snowwhite -R> 567
     */
    private val number = Regex(NUMBER_PATTERN)

    /**
     * Example: Onepunch-Man Punch Ver002 028 -R> Onepunch-Man Punch 028
     */
    private val unwanted = Regex("""\b(?:ver|version)[^a-z]?[0-9]+""")

    /**
     * Example: One Piece 12 special -R> One Piece 12special
     */
    private val unwantedWhiteSpace = Regex("""\s(?=extra|special|omake)""")

    /**
     * A volume or season, the short forms only right before the number since "s" also ends words.
     * Example: Mokushiroku Alice Vol.1 Ch. 4: Misrepresentation -R> 1, The Gamer S3 - Chapter 20 -R> 3
     */
    private val volume = Regex("""\b(?:(?:vol(?:ume)?|season)[^a-z0-9]? *|[vs]\.?)([0-9]+(?:\.[0-9]+)?)\b""")

    /**
     * Example: Chapter 1.5 Part II -R> b
     */
    private val part = Regex("""\bpart\.? *([0-9]+|i{1,3}|iv|vi{0,3}|ix|x)\b""")

    private val romanNumerals = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")

    /**
     * Example: Group 2 Chapter 386 -R> Group # Chapter #
     */
    private val anyNumber = Regex("""[0-9]+(?:\.[0-9]+)?""")

    /**
     * A number after this is the chapter number, even when every similar name has the same one.
     * Example: Oshi no Ko Chapter 5 Part 1 -R> 5a
     */
    private val chapterPrefix = Regex("""(?:\b(?:ch|chap|chapter|ep|episode)\.? *|#)$""")

    /**
     * Example: Bonus Chapter: Beach Episode
     */
    private val bonus = Regex("""\b(?:extra|bonus|omake|special|side ?story|afterword|interlude)""")

    /**
     * Example: Prologue: The Beginning -R> 0
     */
    private val prologue = Regex("""\b(?:prologue|one.?shot|pilot)\b""")

    /**
     * Recognizes the numbers of [chapters], given from the most to the least recent, using the whole list for what a
     * name alone doesn't tell: numbers every similar name shares aren't the chapter number, and chapters without a
     * number are numbered after the chapters around them.
     */
    fun parseChapterNumbers(mangaTitle: String, chapters: List<Chapter>): List<Chapter> {
        val names = chapters.map { cleanName(mangaTitle, it.name) }
        // Taken out before reading the names, so a number like the 2 in "Group 2 Chapter 386" can't be picked
        val sharedNumbers = findSharedNumbers(names, chapters)
        val chapterNumbers = Array(chapters.size) { index ->
            val current = chapters[index].number
            if (current == MangaOrdinal.Unknown) {
                parseName(names[index].removeRanges(sharedNumbers[index]))
            } else {
                current
            }
        }
        // Only from the name: newer chapters may not be in a volume yet, so neighbours don't tell
        val volumes = Array(chapters.size) { index ->
            chapters[index].volume?.takeIf { it.isKnown }
                ?: volume.find(names[index])?.groupValues?.get(1)?.let(MangaOrdinal::parse)
        }

        fillChapterNumbers(names, chapters, chapterNumbers, volumes)
        return chapters.mapIndexed { index, chapter ->
            chapter.copy(
                volume = chapter.volume?.let { volumes[index] },
                number = chapter.number?.let { chapterNumbers[index] },
            )
        }
    }

    fun fromDouble(chapterNumber: Double): MangaOrdinal? {
        return chapterNumber.takeIf { it.isFinite() && it > -1 }?.let(MangaOrdinal::of)
    }

    private fun cleanName(mangaTitle: String, chapterName: String): String {
        return chapterName.lowercase().replace(mangaTitle.lowercase(), "")
    }

    /**
     * Replaces [ranges] with spaces, from the last so the earlier ones stay where they are.
     */
    private fun String.removeRanges(ranges: List<IntRange>): String {
        return ranges.sortedByDescending { it.first }.fold(this) { name, range -> name.replaceRange(range, " ") }
    }

    /**
     * Finds the numbers that are the same in every name of a group of at least three names that only differ in their
     * numbers, e.g. the 2 in "Group 2 Chapter 385". Chapters with a number from the source are left out.
     */
    private fun findSharedNumbers(names: List<String>, chapters: List<Chapter>): List<List<IntRange>> {
        val matches = names.map { anyNumber.findAll(it).toList() }
        val sharedNumbers = MutableList(names.size) { emptyList<IntRange>() }
        names.indices
            .filter { chapters[it].number == MangaOrdinal.Unknown }
            // Grouped by all but their numbers, so that the nth number of each name means the same thing
            .groupBy { names[it].replace(anyNumber, "#") }
            .values
            // Fewer names could share a number by chance
            .filter { it.size >= 3 }
            .forEach { group ->
                val first = matches[group.first()]
                val (sharedSlots, otherSlots) = first.indices.partition { slot ->
                    group.all { matches[it][slot].value == first[slot].value }
                }
                // Something has to be left to tell the chapters apart
                if (otherSlots.isEmpty()) return@forEach
                // Parts of a chapter share its number, e.g. the 5 of "Chapter 5 Part 1" and "Chapter 5 Part 2"
                val removableSlots = sharedSlots.filterNot { slot ->
                    chapterPrefix.containsMatchIn(names[group.first()].substring(0, first[slot].range.first))
                }
                group.forEach { index -> sharedNumbers[index] = removableSlots.map { matches[index][it].range } }
            }
        return sharedNumbers
    }

    /**
     * Numbers runs of chapters without a number after the chapters around them, only within a volume since chapter
     * numbers may start over in the next one:
     * - between two chapters, the missing whole numbers when they fit, e.g. 2, ?, 4 -R> 3, or else 10, ?, 11 -R> 10.5
     * - after the newest chapter, only bonus chapters, e.g. 100, Afterword -R> 100.5
     * - before the oldest chapter, only a prologue, which gets 0, and volume 0 when the chapter after it has a volume
     */
    private fun fillChapterNumbers(
        names: List<String>,
        chapters: List<Chapter>,
        chapterNumbers: Array<MangaOrdinal?>,
        volumes: Array<MangaOrdinal?>,
    ) {
        chapterNumbers.nullRuns(chapters).forEach { run ->
            val newer = chapterNumbers.getOrNull(run.first - 1)?.takeIf { !it.whole.startsWith('-') }
            val older = chapterNumbers.getOrNull(run.last + 1)?.takeIf { !it.whole.startsWith('-') }
            val olderVolume = volumes.getOrNull(run.last + 1)
            val bonuses = run.count { bonus.containsMatchIn(names[it]) }
            when {
                newer != null && older != null -> {
                    val isSameVolume = volumes[run.first - 1] == olderVolume && volumes.isWithinVolume(run, olderVolume)
                    // Out of order chapters tell nothing about the ones between them
                    if (newer.copy(part = null) <= older || !isSameVolume) return@forEach
                    val isWhole = newer.decimals == null && newer.part == null &&
                        older.decimals == null && older.part == null
                    val olderWhole = older.whole.toLongOrNull()
                    val newerWhole = newer.whole.toLongOrNull()
                    // Bonus chapters aren't missing chapters even when they would fit, e.g. 2, Bonus, 4 -R> 2.5
                    if (
                        bonuses == 0 &&
                        isWhole &&
                        olderWhole != null &&
                        newerWhole != null &&
                        newerWhole - olderWhole - 1 == run.count().toLong()
                    ) {
                        run.forEach { chapterNumbers[it] = MangaOrdinal("${olderWhole + (run.last + 1 - it)}") }
                    } else {
                        // Never past the next whole number, which may still be a chapter to come
                        chapterNumbers.fillBetween(run, older, newer)
                    }
                }
                older != null -> {
                    // Newer chapters without a number may as well be announcements
                    if (bonuses < run.count() || !volumes.isWithinVolume(run, olderVolume)) return@forEach
                    chapterNumbers.fillBetween(run, older, upper = null)
                }
                // When the first chapter is already 0, that's the prologue
                newer != null && newer > MangaOrdinal("0") -> {
                    run.filter { prologue.containsMatchIn(names[it]) }.forEach {
                        chapterNumbers[it] = MangaOrdinal("0")
                        if (volumes[it] == null && volumes[run.first - 1] != null) volumes[it] = MangaOrdinal("0")
                    }
                }
            }
        }
    }

    /**
     * Returns the ranges of consecutive chapters without a number.
     */
    private fun Array<MangaOrdinal?>.nullRuns(chapters: List<Chapter>): List<IntRange> {
        val runs = mutableListOf<IntRange>()
        var start = 0
        while (start < size) {
            if (this[start] != null || chapters[start].number == null) {
                start++
                continue
            }
            val end = (start..<size).firstOrNull { this[it] != null || chapters[it].number == null } ?: size
            runs.add(start..<end)
            start = end
        }
        return runs
    }

    /**
     * Whether the chapters of [run] are in no volume or in [volume], the one of the chapters their numbers come from.
     */
    private fun Array<MangaOrdinal?>.isWithinVolume(run: IntRange, volume: MangaOrdinal?): Boolean {
        return run.all { this[it] == null || this[it] == volume }
    }

    /**
     * Numbers [run] between [lower] and [upper], the least recent getting the lowest: .5, .6 and so on after the whole
     * number, e.g. 10, ?, ?, 11 -R> 10.5, 10.6, or decimals/parts that stay in version order when those don't fit.
     */
    private fun Array<MangaOrdinal?>.fillBetween(run: IntRange, lower: MangaOrdinal, upper: MangaOrdinal?) {
        val count = run.count()
        val tenths = (5..9)
            .map { MangaOrdinal(lower.whole, "$it") }
            .filter { it > lower && (upper == null || it < upper) }
        if (tenths.size >= count) {
            run.reversed().forEachIndexed { index, chapter -> this[chapter] = tenths[index] }
            return
        }
        if (upper == null || upper.whole != lower.whole) {
            val lowerDecimal = lower.decimals?.let { decimals ->
                if (decimals.startsWith('0')) 0L else decimals.toLongOrNull()
            }
            if (lower.decimals == null || lowerDecimal != null) {
                val start = maxOf(5L, (lowerDecimal ?: 0L) + 1L)
                run.reversed().forEachIndexed { index, chapter ->
                    this[chapter] = MangaOrdinal(lower.whole, "${start + index}")
                }
                return
            }
        }
        val firstPart = lower.part?.inc() ?: 'a'
        val parts = (firstPart..'z')
            .map { lower.copy(part = it) }
            .filter { upper == null || it < upper }
        if (parts.size >= count) {
            run.reversed().forEachIndexed { index, chapter -> this[chapter] = parts[index] }
        }
    }

    /**
     * Returns the chapter number in [name], a chapter name with the manga title removed, or `null` if it has none. A
     * part after the chapter number becomes its letter, e.g. Chapter 1.5 Part I -R> 1.5a.
     */
    private fun parseName(name: String): MangaOrdinal? {
        // The volume can't also be the chapter number
        val withoutVolume = volume.replace(name, " ")
        val partMatch = part.find(withoutVolume)
        val partLetter = partMatch?.groupValues?.get(1)?.let(::parsePart)?.takeIf { it in 1..26 }?.let { 'a' + it - 1 }
        if (partMatch != null && partLetter != null) {
            parseNumber(withoutVolume.removeRange(partMatch.range))?.let { number ->
                // A letter written in the number is what the source numbers the chapter by
                return if (number.part == null) number.copy(part = partLetter) else number
            }
        }
        // Without another number, e.g. "Part 3", the part is the chapter number
        return parseNumber(withoutVolume)
    }

    private fun parsePart(part: String): Int = part.toIntOrNull() ?: (romanNumerals.indexOf(part) + 1)

    /**
     * Returns the number after "ch." or else the first one, leaving out version tags when there are several.
     */
    private fun parseNumber(name: String): MangaOrdinal? {
        val cleanName = name
            .trim()
            // Some sources write decimals and letters with these, e.g. 300,a and 122-a
            .replace(',', '.')
            .replace('-', '.')
            .replace(unwantedWhiteSpace, "")

        val numbers = number.findAll(cleanName).toList()
        if (numbers.size > 1) {
            val withoutTags = unwanted.replace(cleanName, "")
            (basic.find(withoutTags) ?: number.find(withoutTags))?.let { return it.toRecognizedNumber() }
        }
        return numbers.firstOrNull()?.toRecognizedNumber()
    }

    /**
     * Example: 12.5 -R> 12.5, 12.extra -R> 12.99, 12.a -R> 12a
     */
    private fun MatchResult.toRecognizedNumber(): MangaOrdinal {
        val (whole, decimal, alpha) = destructured
        return when {
            decimal.isEmpty() && "extra" in alpha -> MangaOrdinal.parse("$whole.99")
            decimal.isEmpty() && "omake" in alpha -> MangaOrdinal.parse("$whole.98")
            decimal.isEmpty() && "special" in alpha -> MangaOrdinal.parse("$whole.97")
            // Only up to i, like the decimals they used to stand for, since others are rather words like 5v2
            else -> {
                val letter = alpha.trimStart('.').singleOrNull()?.takeIf { it in 'a'..'i' }
                MangaOrdinal.parse(whole + decimal).copy(part = letter)
            }
        }
    }
}
