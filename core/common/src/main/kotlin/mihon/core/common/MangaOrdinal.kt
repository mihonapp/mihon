package mihon.core.common

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * A volume or chapter number, such as "1", "1.5", "1a" or "-1", sorted like a version: 1.9, 1.10, 1.11.
 */
data class MangaOrdinal(
    val whole: String,
    val decimals: String? = null,
    val part: Char? = null,
) : Comparable<MangaOrdinal> {

    val isKnown: Boolean
        get() = this != Unknown

    val value: Double
        get() {
            val tenths = part?.let { it - 'a' + 1 }?.takeIf { it < 10 }
            return "$whole.${decimals ?: tenths ?: 0}".toDoubleOrNull() ?: Double.NaN
        }

    /*
     * Compares numbers of any length as digit strings (by length, then text).
     * For decimals, more leading zeros sort first (1.05 < 1.1), and ties
     * compare the remaining digits the same way (1.9 < 1.10).
     */
    override fun compareTo(other: MangaOrdinal): Int {
        val isNegative = whole.startsWith('-')
        if (isNegative != other.whole.startsWith('-')) return if (isNegative) -1 else 1
        val result = compareDigits(whole.removePrefix("-"), other.whole.removePrefix("-"))
            .takeIf { it != 0 }
            ?: compareDecimals(decimals, other.decimals).takeIf { it != 0 }
            ?: compareValues(part, other.part)
        return if (isNegative) -result else result
    }

    override fun toString(): String = whole + decimals?.let { ".$it" }.orEmpty() + (part ?: "")

    companion object {
        val Unknown = MangaOrdinal("nan")

        private val pattern = Regex("""(-?)0*([0-9]+)(?:\.([0-9]+))?([a-z])?""")

        private fun compareDigits(a: String, b: String): Int {
            val aTrimmed = a.trimStart('0')
            val bTrimmed = b.trimStart('0')
            return aTrimmed.length.compareTo(bTrimmed.length).takeIf { it != 0 }
                ?: aTrimmed.compareTo(bTrimmed)
        }

        private fun compareDecimals(a: String?, b: String?): Int {
            if (a == b) return 0
            if (a == null) return -1
            if (b == null) return 1
            val aTrimmed = a.trimStart('0')
            val bTrimmed = b.trimStart('0')
            val leadingZeros = (b.length - bTrimmed.length).compareTo(a.length - aTrimmed.length)
            if (leadingZeros != 0) return leadingZeros
            return aTrimmed.length.compareTo(bTrimmed.length).takeIf { it != 0 }
                ?: aTrimmed.compareTo(bTrimmed)
        }

        fun parse(text: String): MangaOrdinal {
            val (sign, whole, decimals, part) = pattern.matchEntire(text)?.destructured ?: return Unknown
            val knownDecimals = decimals.takeIf { it.trim('0').isNotEmpty() }
            val isZero = whole == "0" && knownDecimals == null
            return MangaOrdinal(if (isZero) whole else sign + whole, knownDecimals, part.firstOrNull())
        }

        fun of(value: Double): MangaOrdinal {
            val thousandths = (abs(value) * 1000).roundToLong()
            val sign = if (value < 0 && thousandths > 0) "-" else ""
            val decimals = (thousandths % 1000).toString().padStart(3, '0').trimEnd('0')
            return MangaOrdinal("$sign${thousandths / 1000}", decimals.ifEmpty { null })
        }
    }
}
