/* Adapted from AniSync (GPL-3.0): https://github.com/Marco-9456/AniSync
 * Upstream revision 848b67e1dcf01ecf17584df690ffef101c1abdb0; modified for Ryko. */
package com.ryko.app.domain.parser

internal object RichTextPostProcessor {
    // An absolute width at/above this is treated as a full-width banner/divider rather than a
    // grid thumbnail, so it gets its own row instead of being packed into an image grid.
    private const val FULL_WIDTH_IMAGE_THRESHOLD = 400

    fun groupInlineBlocks(rawBlocks: List<RichTextBlock>): List<RichTextBlock> {
        val result = mutableListOf<RichTextBlock>()
        // The inline parser marks a markdown blank line with a zero-width paragraph so the grouping
        // pass keeps the two sides apart. Grouping is already done by the time this runs, and the
        // marker would otherwise draw an empty line on top of the gap the blocks already have —
        // three times the paragraph spacing AniList itself shows.
        val blocks = rawBlocks.filterNot { it.isBlankLineMarker() }
        var index = 0

        while (index < blocks.size) {
            val block = blocks[index]

            // Group contiguous Images to prevent buggy text wrapping, but keep full-width images
            // (banners/dividers) on their own row — packing a wide divider into a FlowRow with small
            // thumbnails (e.g. 20% "Day N" tiles) shoves the grid out of alignment.
            if (block is RichTextBlock.Image) {
                val align = block.align
                val flowGroup = block.flowGroup
                val run = mutableListOf<RichTextBlock.Image>()
                // Same alignment is not enough: images only share a row when they shared an HTML
                // block. A cover alone in its own `<center>` must stay above the row of thumbnails
                // in the next one, the way the site lays them out.
                while (index < blocks.size &&
                    blocks[index].let {
                        it is RichTextBlock.Image && it.align == align && it.flowGroup == flowGroup
                    }
                ) {
                    run.add(blocks[index] as RichTextBlock.Image)
                    index++
                }

                val pending = mutableListOf<RichTextBlock.Image>()
                fun flushPending() {
                    when (pending.size) {
                        0 -> Unit
                        1 -> result.add(pending.first())
                        else -> result.add(RichTextBlock.InlineGroup(pending.toList(), align))
                    }
                    pending.clear()
                }
                for (img in run) {
                    if (img.isFullWidthImage()) {
                        flushPending()
                        result.add(img)
                    } else {
                        pending.add(img)
                    }
                }
                flushPending()
                continue
            }

            // Merge contiguous lists into one. AniList markup can split a single logical
            // list across blocks — e.g. a stranded markdown bullet followed by a real <ul> —
            // which would otherwise render as two lists with a gap between them.
            if (block is RichTextBlock.ListBlock) {
                val align = block.align
                val mergedItems = mutableListOf<ListItem>()
                while (index < blocks.size &&
                    blocks[index].let { it is RichTextBlock.ListBlock && it.align == align }
                ) {
                    mergedItems.addAll((blocks[index] as RichTextBlock.ListBlock).items)
                    index++
                }
                result.add(recursivelyGroupChildren(RichTextBlock.ListBlock(mergedItems, align)))
                continue
            }

            // Group contiguous AnilistLinks together
            if (block is RichTextBlock.AnilistLink) {
                val group = mutableListOf<RichTextBlock>()
                val align = block.align
                while (index < blocks.size && blocks[index] is RichTextBlock.AnilistLink && blocks[index].align == align) {
                    group.add(blocks[index])
                    index++
                }
                if (group.size > 1) {
                    result.add(RichTextBlock.InlineGroup(group, align))
                } else {
                    result.add(group.first())
                }
                continue
            }

            // Text blocks are NO LONGER grouped here to ensure explicit block-level vertical alignment
            result.add(recursivelyGroupChildren(block))
            index++
        }

        return result
    }

    private fun RichTextBlock.isBlankLineMarker(): Boolean =
        this is RichTextBlock.Text &&
            kind == RichTextTextKind.Paragraph &&
            inlines.size == 1 &&
            (inlines.first() as? RichTextInline.Text)?.value == "​"

    /**
     * Whether an image should occupy a full row rather than join a thumbnail grid: a percent width
     * near 100, no explicit width (renders fillMaxWidth), or a large absolute width.
     */
    private fun RichTextBlock.Image.isFullWidthImage(): Boolean = when {
        isPercent -> (width ?: 100) >= 90
        width == null -> true
        else -> width >= FULL_WIDTH_IMAGE_THRESHOLD
    }

    fun extractImageUrls(blocks: List<RichTextBlock>): List<String> {
        val urls = mutableListOf<String>()
        collectImageUrls(blocks, urls)
        return urls
    }

    private fun recursivelyGroupChildren(block: RichTextBlock): RichTextBlock = when (block) {
        is RichTextBlock.Spoiler -> block.copy(children = groupInlineBlocks(block.children))
        is RichTextBlock.Blockquote -> block.copy(children = groupInlineBlocks(block.children))
        is RichTextBlock.Table -> block.copy(
            rows = block.rows.map { row ->
                TableRow(
                    row.cells.map { cell ->
                        cell.copy(children = groupInlineBlocks(cell.children))
                    }
                )
            }
        )

        is RichTextBlock.ListBlock -> block.copy(
            items = block.items.map { item ->
                ListItem(
                    children = groupInlineBlocks(item.children),
                    bullet = item.bullet
                )
            }
        )

        is RichTextBlock.InlineGroup -> block.copy(
            children = groupInlineBlocks(block.children)
        )

        else -> block
    }

    private fun collectImageUrls(blocks: List<RichTextBlock>, output: MutableList<String>) {
        for (block in blocks) {
            when (block) {
                is RichTextBlock.Image -> output.add(block.url)
                is RichTextBlock.InlineGroup -> {
                    for (child in block.children) {
                        if (child is RichTextBlock.Image) {
                            output.add(child.url)
                        }
                    }
                }

                is RichTextBlock.Spoiler -> collectImageUrls(block.children, output)
                is RichTextBlock.Blockquote -> collectImageUrls(block.children, output)
                is RichTextBlock.ListBlock -> {
                    for (item in block.items) {
                        collectImageUrls(item.children, output)
                    }
                }

                is RichTextBlock.Table -> {
                    for (row in block.rows) {
                        for (cell in row.cells) {
                            collectImageUrls(cell.children, output)
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}