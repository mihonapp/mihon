package android.text

import org.jsoup.Jsoup

interface Spanned : CharSequence

private class SpannedString(private val text: String) : Spanned, CharSequence by text {
    override fun toString(): String = text
}

object Html {
    const val FROM_HTML_MODE_LEGACY: Int = 0
    const val FROM_HTML_MODE_COMPACT: Int = 63

    @JvmStatic
    fun fromHtml(source: String): Spanned {
        return fromHtml(source, FROM_HTML_MODE_LEGACY)
    }

    @JvmStatic
    fun fromHtml(source: String, flags: Int): Spanned {
        return SpannedString(Jsoup.parseBodyFragment(source).text())
    }
}
