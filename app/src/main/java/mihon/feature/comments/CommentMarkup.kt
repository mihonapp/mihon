package mihon.feature.comments

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Turns a comment's HTML into the spans a comment actually uses: emphasis, headings, links, quotes,
 * code, lists, spoilers and pictures. Any other tag is unwrapped to its text.
 *
 * Only `http`, `https` and `mailto` links and `http(s)` pictures are kept.
 */
object CommentMarkup {

    private const val BULLET = "• "

    private val BLOCKS = setOf(
        "p", "div", "li", "blockquote", "pre",
        "h1", "h2", "h3", "h4", "h5", "h6",
    )

    /** The spans of [html], with [baseUrl] resolving relative links. */
    fun parse(html: String, baseUrl: String? = null): List<CommentSpan> {
        val body = Jsoup.parseBodyFragment(html, baseUrl.orEmpty()).body()
        body.select("script, style, noscript, template, iframe").remove()

        val spans = mutableListOf<CommentSpan>()
        body.childNodes().forEach { walk(it, Style(), spans) }

        // Sites that wrap every word in its own tag would otherwise give one span per word.
        val merged = mutableListOf<CommentSpan>()
        spans.forEach { span ->
            if (span.text.isEmpty() && span.image == null) return@forEach
            val last = merged.lastOrNull()
            if (last != null && last.sameStyleAs(span)) {
                merged[merged.lastIndex] = last.copy(text = last.text + span.text)
            } else {
                merged += span
            }
        }
        merged.collapseBlankLines()

        while (merged.isNotEmpty() && merged.first().isBlank()) merged.removeAt(0)
        val lastWords = merged.indexOfLast { it.image == null && it.text.isNotBlank() }
        return merged.mapIndexedNotNull { index, span ->
            when {
                span.image != null || index < lastWords -> span
                index == lastWords -> span.copy(text = span.text.trimEnd())
                else -> null
            }
        }
    }

    /**
     * [spans] as the blocks the sheet stacks: runs of text, and the pictures between them.
     *
     * A picture ends its line, since it can't sit inside an `AnnotatedString` before its size is known.
     */
    fun blocks(spans: List<CommentSpan>): List<CommentBlock> {
        val blocks = mutableListOf<CommentBlock>()
        val run = mutableListOf<CommentSpan>()
        fun endRun() {
            run.trimmed()?.let { blocks += CommentBlock.Text(it) }
            run.clear()
        }
        spans.forEach { span ->
            val image = span.image
            if (image == null) {
                run += span
                return@forEach
            }
            endRun()
            val last = blocks.lastOrNull()
            if (last is CommentBlock.Media) {
                blocks[blocks.lastIndex] = CommentBlock.Media(last.urls + image)
            } else {
                blocks += CommentBlock.Media(listOf(image))
            }
        }
        endRun()
        return blocks
    }

    fun plainText(html: String): String = parse(html).joinToString("") { it.text }.trim()

    private fun walk(node: Node, style: Style, out: MutableList<CommentSpan>) {
        when (node) {
            is TextNode -> {
                val text = node.wholeText.replace(' ', ' ')
                if (style.link != null) {
                    out += style.span(text)
                    return
                }
                var at = 0
                BARE_LINK.findAll(text).forEach { match ->
                    val url = match.value
                    out += style.span(text.substring(at, match.range.first))
                    out += style.copy(link = if (url.startsWith("www.", true)) "https://$url" else url).span(url)
                    at = match.range.last + 1
                }
                out += style.span(text.substring(at))
            }
            is Element -> {
                val tag = node.normalName()
                if (tag == "br") {
                    out += style.span("\n")
                    return
                }
                if (tag == "img" || tag == "video") {
                    val source = node.imageSource()
                        ?: node.select("source").firstNotNullOfOrNull { it.imageSource() }
                    source?.let { out += style.with(node).span("").copy(image = it) }
                    return
                }
                // On the way in, so nested blocks don't each add a line of their own.
                if (tag in BLOCKS && out.isNotEmpty() && !out.last().text.endsWith("\n")) {
                    out += style.span("\n")
                }
                val nested = style.with(node)
                if (tag == "li") out += nested.span(BULLET)
                node.childNodes().forEach { walk(it, nested, out) }
                if (tag in BLOCKS) out += style.span("\n")
            }
            else -> Unit
        }
    }

    private data class Style(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val strikethrough: Boolean = false,
        val underline: Boolean = false,
        val code: Boolean = false,
        val quote: Boolean = false,
        val heading: Boolean = false,
        val spoiler: Boolean = false,
        val link: String? = null,
    ) {
        fun span(text: String) = CommentSpan(
            text = text,
            bold = bold,
            italic = italic,
            strikethrough = strikethrough,
            underline = underline,
            code = code,
            quote = quote,
            heading = heading,
            spoiler = spoiler,
            link = link,
        )

        fun with(element: Element): Style {
            val inherited = if (element.isSpoilerMarker()) copy(spoiler = true) else this
            return when (element.normalName()) {
                "b", "strong" -> inherited.copy(bold = true)
                "i", "em", "cite" -> inherited.copy(italic = true)
                "s", "del", "strike" -> inherited.copy(strikethrough = true)
                "u", "ins" -> inherited.copy(underline = true)
                "h1", "h2", "h3", "h4", "h5", "h6" -> inherited.copy(heading = true)
                "code", "kbd", "samp", "tt", "pre" -> inherited.copy(code = true)
                "blockquote", "q" -> inherited.copy(quote = true)
                "a" -> inherited.copy(link = element.linkTarget())
                else -> inherited
            }
        }
    }
}

/**
 * Leaves at most one blank line in a row and no indent at the start of a line, since sites pad
 * comments with runs of `<br>` and empty paragraphs. Code keeps its layout.
 */
private fun MutableList<CommentSpan>.collapseBlankLines() {
    // Starting full drops line breaks at the very top.
    var breaks = MAX_BREAKS
    val iterator = listIterator()
    while (iterator.hasNext()) {
        val span = iterator.next()
        if (span.image != null) continue
        if (span.code) {
            breaks = if (span.text.endsWith('\n')) 1 else 0
            continue
        }
        val text = buildString {
            span.text.forEach { char ->
                when {
                    char == '\n' -> if (breaks < MAX_BREAKS) {
                        while (endsWith(' ') || endsWith('\t')) setLength(length - 1)
                        append(char)
                        breaks++
                    }
                    char.isWhitespace() && breaks > 0 -> Unit
                    else -> {
                        append(char)
                        breaks = 0
                    }
                }
            }
        }
        if (text.isEmpty()) iterator.remove() else iterator.set(span.copy(text = text))
    }
}

private fun List<CommentSpan>.trimmed(): List<CommentSpan>? {
    val first = indexOfFirst { it.text.isNotBlank() }
    if (first < 0) return null
    val last = indexOfLast { it.text.isNotBlank() }
    return subList(first, last + 1).mapIndexed { index, span ->
        var text = span.text
        if (index == 0) text = text.trimStart()
        if (index == last - first) text = text.trimEnd()
        span.copy(text = text)
    }
}

private const val MAX_BREAKS = 2

// The class name is the one thing spoiler markup shares across comment systems.
private fun Element.isSpoilerMarker(): Boolean =
    hasAttr("data-spoiler") || classNames().any { it.contains("spoiler", ignoreCase = true) }

private fun Element.linkTarget(): String? {
    val href = attr("abs:href").ifEmpty { attr("href") }
    return href.takeIf { url -> LINK_SCHEMES.any { url.startsWith(it, ignoreCase = true) } }
}

// Lazy-loading comment systems put a placeholder in `src`.
private fun Element.imageSource(): String? =
    sequenceOf("data-src", "data-lazy-src", "src")
        .map { absUrl(it) }
        .firstOrNull { url -> IMAGE_SCHEMES.any { url.startsWith(it, ignoreCase = true) } }

private val LINK_SCHEMES = listOf("http://", "https://", "mailto:")
private val IMAGE_SCHEMES = listOf("http://", "https://")

/** An address in plain text, without the punctuation that usually follows one. */
private val BARE_LINK = Regex("""(?:https?://|www\.)[^\s<>"]*[^\s<>"'.,;:!?)\]}]""", RegexOption.IGNORE_CASE)

data class CommentSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strikethrough: Boolean = false,
    val underline: Boolean = false,
    val code: Boolean = false,
    val quote: Boolean = false,
    val heading: Boolean = false,
    val spoiler: Boolean = false,
    val link: String? = null,
    /** A picture instead of text, with an empty [text]. */
    val image: String? = null,
) {
    fun isBlank(): Boolean = image == null && text.isBlank()

    fun sameStyleAs(other: CommentSpan): Boolean =
        image == null &&
            other.image == null &&
            bold == other.bold &&
            italic == other.italic &&
            strikethrough == other.strikethrough &&
            underline == other.underline &&
            code == other.code &&
            quote == other.quote &&
            heading == other.heading &&
            spoiler == other.spoiler &&
            link == other.link
}

sealed interface CommentBlock {
    data class Text(val spans: List<CommentSpan>) : CommentBlock

    /** Pictures with nothing between them. */
    data class Media(val urls: List<String>) : CommentBlock
}
