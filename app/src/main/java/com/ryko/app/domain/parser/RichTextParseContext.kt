/* Adapted from AniSync (GPL-3.0): https://github.com/Marco-9456/AniSync
 * Upstream revision 848b67e1dcf01ecf17584df690ffef101c1abdb0; modified for Ryko. */
package com.ryko.app.domain.parser

private const val NEWLINE = '\n'

internal class ParseContext(
    val config: ParserConfig,
    val blocks: MutableList<RichTextBlock> = mutableListOf(),
    val warnings: MutableList<ParseWarning> = mutableListOf(),
    val align: RichTextAlignment = RichTextAlignment.Start,
    val currentLinkUrl: String? = null,
    val listDepth: Int = 0,
    /** Inside an `<h1>`..`<h5>`, whose text is final: no line in it starts a list, rule or heading. */
    val inHeading: Boolean = false
) {
    private val inlineBuffer = mutableListOf<RichTextInline>()
    var hasBufferedInlineContent: Boolean = false
        private set

    fun appendText(text: String) {
        if (text.isEmpty()) return
        val last = inlineBuffer.lastOrNull()
        // AniList's asHtml writes every line break as `<br />` followed by a real newline. That
        // newline is insignificant HTML whitespace next to a break, so keeping it would draw a
        // second empty line and turn a `<br /><br />` spacer into three of them.
        val value = if (last is RichTextInline.LineBreak) text.trimStart(NEWLINE) else text
        if (value.isEmpty()) return
        if (last is RichTextInline.Text) {
            inlineBuffer[inlineBuffer.lastIndex] = RichTextInline.Text(last.value + value)
        } else {
            inlineBuffer.add(RichTextInline.Text(value))
        }
        hasBufferedInlineContent = true
    }

    fun appendInline(inline: RichTextInline) {
        if (inline is RichTextInline.Text) {
            appendText(inline.value)
            return
        }
        // Mirror of the rule in appendText, for markup that puts the newline before the break.
        if (inline is RichTextInline.LineBreak) dropTrailingNewline()
        inlineBuffer.add(inline)
        hasBufferedInlineContent = true
    }

    private fun dropTrailingNewline() {
        val last = inlineBuffer.lastOrNull()
        if (last !is RichTextInline.Text || !last.value.endsWith(NEWLINE)) return
        val trimmed = last.value.trimEnd(NEWLINE)
        if (trimmed.isEmpty()) {
            inlineBuffer.removeAt(inlineBuffer.lastIndex)
        } else {
            inlineBuffer[inlineBuffer.lastIndex] = RichTextInline.Text(trimmed)
        }
    }

    fun flushText(kind: RichTextTextKind = RichTextTextKind.Paragraph) {
        if (!hasBufferedInlineContent) {
            inlineBuffer.clear()
            return
        }

        val trimmed = trimEdgeInlineText(inlineBuffer)
        if (!isBlankInlineList(trimmed)) {
            blocks.add(
                RichTextBlock.Text(
                    inlines = trimmed,
                    kind = kind,
                    align = align
                )
            )
        }

        inlineBuffer.clear()
        hasBufferedInlineContent = false
    }

    fun consumeInlineBufferTrimmed(): List<RichTextInline> {
        val trimmed = trimEdgeInlineText(inlineBuffer)
        inlineBuffer.clear()
        hasBufferedInlineContent = false
        return trimmed
    }

    fun appendInlines(inlines: List<RichTextInline>) {
        for (inline in inlines) {
            appendInline(inline)
        }
    }

    fun emitBlock(block: RichTextBlock) {
        blocks.add(block)
    }

    fun endsWithNewline(): Boolean {
        val tail = inlineBuffer.lastOrNull() ?: return false
        return when (tail) {
            is RichTextInline.LineBreak -> true
            is RichTextInline.Text -> tail.value.endsWith("\n")
            else -> false
        }
    }

    fun hasOnlyInlineBufferContent(): Boolean = blocks.isEmpty()

    fun detached(
        align: RichTextAlignment = this.align,
        currentLinkUrl: String? = this.currentLinkUrl,
        listDepth: Int = this.listDepth,
        inHeading: Boolean = this.inHeading
    ): ParseContext = ParseContext(
        config = config,
        blocks = mutableListOf(),
        warnings = warnings,
        align = align,
        currentLinkUrl = currentLinkUrl,
        listDepth = listDepth,
        inHeading = inHeading
    )

    fun shared(
        align: RichTextAlignment = this.align,
        currentLinkUrl: String? = this.currentLinkUrl,
        listDepth: Int = this.listDepth
    ): ParseContext = ParseContext(
        config = config,
        blocks = blocks,
        warnings = warnings,
        align = align,
        currentLinkUrl = currentLinkUrl,
        listDepth = listDepth,
        inHeading = inHeading
    )
}
