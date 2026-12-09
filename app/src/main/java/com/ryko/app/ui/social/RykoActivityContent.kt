package com.ryko.app.ui.social

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage

private sealed interface FeedContentPart {
    data class TextPart(val value: String) : FeedContentPart
    data class ImagePart(val url: String) : FeedContentPart
    data class LinkPart(val label: String, val url: String) : FeedContentPart
}

private val feedMarkup = Regex(
    """(?is)(?:~~~)?img\d+\((https?://[^)\s]+)\)(?:~~~)?|\[([^\]]+)]\((https?://[^)\s]+)\)|<a\s+href=["']([^"']+)["']>(.*?)</a>|<a>(.*?)</a>|<br\s*/?>"""
)

private fun parseFeedContent(raw: String): List<FeedContentPart> {
    val parts = mutableListOf<FeedContentPart>()
    var cursor = 0
    for (match in feedMarkup.findAll(raw)) {
        if (match.range.first > cursor) {
            val plain = cleanFeedText(raw.substring(cursor, match.range.first))
            if (plain.isNotBlank()) parts += FeedContentPart.TextPart(plain)
        }
        val imageUrl = match.groups[1]?.value
        val markdownLabel = match.groups[2]?.value
        val markdownUrl = match.groups[3]?.value
        val htmlUrl = match.groups[4]?.value
        val htmlLabel = match.groups[5]?.value
        val bareAnchorLabel = match.groups[6]?.value
        when {
            imageUrl != null -> parts += FeedContentPart.ImagePart(imageUrl)
            markdownLabel != null && markdownUrl != null ->
                parts += FeedContentPart.LinkPart(cleanFeedText(markdownLabel), markdownUrl)
            htmlUrl != null ->
                parts += FeedContentPart.LinkPart(cleanFeedText(htmlLabel.orEmpty()), htmlUrl)
            bareAnchorLabel != null ->
                parts += FeedContentPart.TextPart(cleanFeedText(bareAnchorLabel))
        }
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        val plain = cleanFeedText(raw.substring(cursor))
        if (plain.isNotBlank()) parts += FeedContentPart.TextPart(plain)
    }
    return parts
}

private fun cleanFeedText(value: String): String =
    value.replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("<[^>]*>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("~{2,}"), "")
        .trim()

@Composable
fun RykoActivityContent(
    raw: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val parts = remember(raw) { parseFeedContent(raw) }
    var expandedImage by remember(raw) { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        parts.forEach { part ->
            when (part) {
                is FeedContentPart.TextPart -> Text(
                    part.value,
                    style = MaterialTheme.typography.bodyLarge,
                    lineHeight = MaterialTheme.typography.bodyLarge.lineHeight,
                )
                is FeedContentPart.LinkPart -> Text(
                    part.label.ifBlank { part.url },
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.clickable {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(part.url)))
                        }
                    },
                )
                is FeedContentPart.ImagePart -> AsyncImage(
                    model = part.url,
                    contentDescription = "Post image or animated GIF",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { expandedImage = part.url },
                )
            }
        }
    }

    expandedImage?.let { imageUrl ->
        Dialog(onDismissRequest = { expandedImage = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = "Full-screen post image or animated GIF",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                )
            }
        }
    }
}
