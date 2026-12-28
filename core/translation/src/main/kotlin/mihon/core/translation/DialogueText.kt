package mihon.core.translation

import java.text.Normalizer
import java.util.Locale

enum class Language(val code: String) {
    Japanese("ja"),
    Korean("ko"),
    Chinese("zh"),
}

internal fun Char.isKana() = this in '\u3041'..'\u30FF' && this != '・' && this != 'ー'

internal fun Char.isHangul() = this in '\uAC00'..'\uD7A3'

private fun Char.isHan() = this in '\u4E00'..'\u9FFF' || this in '\u3400'..'\u4DBF'

/** Whether this is written in a language that's translated, rather than being punctuation or already in English. */
internal fun String.isTranslatable(): Boolean {
    val letters = filter { it.isLetter() && it != 'ー' }
    return letters.count { it.isKana() || it.isHangul() || it.isHan() } * 2 > letters.length
}

/**
 * The text of a bubble as the language model handles it best: drawn-out sounds make it repeat itself until it runs out
 * of room.
 */
internal fun prepareForTranslation(lines: List<String>, language: Language): String {
    val text = lines.joinToString(if (language == Language.Korean) " " else "")
    return Normalizer.normalize(text, Normalizer.Form.NFKC)
        .replace(ellipsis, "…")
        .replace(elongation, "ー")
        .replace(repeatedCharacter, "$1$1")
        .trim()
}

/**
 * The lettering for a [translation], in capitals like comics are, or null when there's nothing in it worth showing.
 */
internal fun letteringFor(translation: String): String? {
    return translation
        .replace(repeatedWord, "$1, $1")
        .replace(drawnOutLetter, "$1$1$1")
        .trim()
        .uppercase(Locale.ENGLISH)
        .takeIf { text -> text.any { it in 'A'..'Z' || it.isDigit() } }
}

private val ellipsis = Regex("""\.{2,}|・{2,}|…{2,}""")
private val elongation = Regex("""[ー~〜]{2,}""")
private val repeatedCharacter = Regex("""(\D)\1{2,}""")
private val repeatedWord = Regex("""\b(\w+)(?:[,\s]+\1\b){2,}""", RegexOption.IGNORE_CASE)
private val drawnOutLetter = Regex("""(\p{L})\1{3,}""", RegexOption.IGNORE_CASE)
