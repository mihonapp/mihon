package com.ryko.app.domain.parser

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class RykoRichTextParserTest {
    @Test
    fun parsesAniListSizedImageMarkupIntoImageBlock() = runBlocking {
        val url = "https://example.com/animated.gif"
        val parsed = RichTextParser.parse("~~~img500($url)~~~")
        assertTrue(parsed.imageUrls.contains(url))
        assertTrue(parsed.blocks.any { it is RichTextBlock.Image && it.url == url })
    }

    @Test
    fun parsesHtmlImageAndKeepsAdjacentText() = runBlocking {
        val url = "https://example.com/post.png"
        val parsed = RichTextParser.parse("<p>Before</p><img src=\"$url\"><p>After</p>")
        assertTrue(parsed.imageUrls.contains(url))
        assertTrue(parsed.blocks.any { it is RichTextBlock.Image && it.url == url })
        assertTrue(parsed.blocks.filterIsInstance<RichTextBlock.Text>().any { block ->
            block.inlines.joinToString("") { (it as? RichTextInline.Text)?.value.orEmpty() }.contains("Before")
        })
    }
}
