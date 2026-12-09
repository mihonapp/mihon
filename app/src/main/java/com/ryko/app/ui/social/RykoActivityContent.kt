package com.ryko.app.ui.social

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.ryko.app.domain.parser.RichTextAlignment
import com.ryko.app.domain.parser.RichTextBlock
import com.ryko.app.domain.parser.RichTextInline
import com.ryko.app.domain.parser.RichTextParser
import com.ryko.app.domain.parser.ParsedRichText

/**
 * Ryko's native renderer for AniList rich activity bodies.
 *
 * Parser adapted from AniSync's GPL-3.0 rich-text parser:
 * https://github.com/Marco-9456/AniSync (revision 848b67e1dcf01ecf17584df690ffef101c1abdb0).
 * The parser is maintained in Ryko's own package; this screen has no AniSync runtime dependency.
 */
@Composable
fun RykoActivityContent(raw: String, modifier: Modifier = Modifier) {
    var parsed by remember(raw) { mutableStateOf<ParsedRichText?>(null) }
    var parseError by remember(raw) { mutableStateOf<String?>(null) }
    var expandedImage by remember(raw) { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    LaunchedEffect(raw) {
        parsed = null
        parseError = null
        try {
            parsed = RichTextParser.parse(raw)
        } catch (error: Exception) {
            parseError = error.message ?: "Could not parse post content."
        }
    }

    val content = parsed
    when {
        content == null && parseError == null -> Box(
            modifier.fillMaxWidth().heightIn(min = 28.dp),
            contentAlignment = Alignment.CenterStart
        ) { Text("Loading post…", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        content == null -> Text(raw, modifier = modifier, style = MaterialTheme.typography.bodyLarge)
        else -> Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            content.blocks.forEach { block ->
                RenderRykoRichBlock(
                    block = block,
                    onImageClick = { expandedImage = it },
                    onOpenLink = { url ->
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    }
                )
            }
        }
    }

    expandedImage?.let { url ->
        Dialog(onDismissRequest = { expandedImage = null }) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                AsyncImage(
                    model = url,
                    contentDescription = "Full-size post image or animated GIF",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().padding(8.dp)
                )
            }
        }
    }
}

@Composable
private fun RenderRykoRichBlock(
    block: RichTextBlock,
    onImageClick: (String) -> Unit,
    onOpenLink: (String) -> Unit
) {
    val alignment = when (block.align) {
        RichTextAlignment.Start -> TextAlign.Start
        RichTextAlignment.Center -> TextAlign.Center
        RichTextAlignment.End -> TextAlign.End
        RichTextAlignment.Justify -> TextAlign.Justify
    }
    when (block) {
        is RichTextBlock.Text -> {
            val text = block.inlines.joinToString("") { it.plainText() }
            if (text.isNotBlank()) {
                val style = when (block.kind) {
                    com.ryko.app.domain.parser.RichTextTextKind.Heading1 -> MaterialTheme.typography.headlineLarge
                    com.ryko.app.domain.parser.RichTextTextKind.Heading2 -> MaterialTheme.typography.headlineMedium
                    com.ryko.app.domain.parser.RichTextTextKind.Heading3 -> MaterialTheme.typography.headlineSmall
                    com.ryko.app.domain.parser.RichTextTextKind.Heading4 -> MaterialTheme.typography.titleLarge
                    com.ryko.app.domain.parser.RichTextTextKind.Heading5 -> MaterialTheme.typography.titleMedium
                    else -> MaterialTheme.typography.bodyLarge
                }
                Text(
                    text = text,
                    style = if (block.monospace) MaterialTheme.typography.bodyMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) else style,
                    textAlign = alignment,
                    fontWeight = if (block.kind.name.startsWith("Heading")) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
        is RichTextBlock.InlineGroup -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.children.forEach { RenderRykoRichBlock(it, onImageClick, onOpenLink) }
        }
        is RichTextBlock.Image -> AsyncImage(
            model = block.url,
            contentDescription = "Post image or animated GIF",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { onImageClick(block.url) }
        )
        is RichTextBlock.CodeBlock -> Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(block.code, modifier = Modifier.fillMaxWidth().padding(12.dp),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        }
        is RichTextBlock.ListBlock -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            block.items.forEach { item ->
                Text((item.bullet ?: "•") + " " + item.children.joinToString(" ") { child -> child.toPlainText() })
            }
        }
        is RichTextBlock.Table -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            block.rows.forEach { row ->
                Text(row.cells.joinToString("   │   ") { cell -> cell.children.joinToString(" ") { it.toPlainText() } })
            }
        }
        is RichTextBlock.Spoiler -> {
            var revealed by remember(block) { mutableStateOf(false) }
            Surface(
                modifier = Modifier.fillMaxWidth().clickable { revealed = !revealed },
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(8.dp)
            ) {
                Column(Modifier.padding(10.dp)) {
                    Text(if (revealed) "Spoiler · tap to hide" else (block.label ?: "Spoiler · tap to reveal"),
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                    if (revealed) block.children.forEach { RenderRykoRichBlock(it, onImageClick, onOpenLink) }
                }
            }
        }
        is RichTextBlock.Blockquote -> Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(8.dp)
        ) {
            Column(Modifier.padding(10.dp)) {
                block.children.forEach { RenderRykoRichBlock(it, onImageClick, onOpenLink) }
            }
        }
        is RichTextBlock.HorizontalRule -> HorizontalDivider()
        is RichTextBlock.YouTube -> Text(
            "▶ Open YouTube video",
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { onOpenLink(block.videoIdOrUrl) }.padding(vertical = 6.dp)
        )
        is RichTextBlock.Video -> Text(
            "Open video",
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { onOpenLink(block.url) }.padding(vertical = 6.dp)
        )
        is RichTextBlock.AnilistLink -> Text(
            block.displayTitle,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable { onOpenLink(block.url) }
        )
    }
}

private fun RichTextInline.plainText(): String = when (this) {
    is RichTextInline.Text -> value
    RichTextInline.LineBreak -> "\n"
    is RichTextInline.Bold -> children.joinToString("") { it.plainText() }
    is RichTextInline.Italic -> children.joinToString("") { it.plainText() }
    is RichTextInline.BoldItalic -> children.joinToString("") { it.plainText() }
    is RichTextInline.Strikethrough -> children.joinToString("") { it.plainText() }
    is RichTextInline.Link -> children.joinToString("") { it.plainText() }
    is RichTextInline.InlineCode -> code
    is RichTextInline.Image -> ""
    is RichTextInline.Spoiler -> children.joinToString("") { it.plainText() }
}

private fun RichTextBlock.toPlainText(): String = when (this) {
    is RichTextBlock.Text -> inlines.joinToString("") { it.plainText() }
    is RichTextBlock.Image -> ""
    is RichTextBlock.InlineGroup -> children.joinToString(" ") { it.toPlainText() }
    is RichTextBlock.CodeBlock -> code
    is RichTextBlock.ListBlock -> items.joinToString(" ") { it.children.joinToString(" ") { child -> child.toPlainText() } }
    is RichTextBlock.Table -> rows.joinToString(" ") { row -> row.cells.joinToString(" ") { it.children.joinToString(" ") { child -> child.toPlainText() } } }
    is RichTextBlock.Spoiler -> children.joinToString(" ") { it.toPlainText() }
    is RichTextBlock.Blockquote -> children.joinToString(" ") { it.toPlainText() }
    is RichTextBlock.HorizontalRule -> ""
    is RichTextBlock.YouTube -> "YouTube"
    is RichTextBlock.Video -> "Video"
    is RichTextBlock.AnilistLink -> displayTitle
}
