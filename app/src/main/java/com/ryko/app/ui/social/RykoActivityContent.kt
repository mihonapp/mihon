package com.ryko.app.ui.social

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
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
    data class YouTubePart(val url: String) : FeedContentPart
    data class VideoPart(val url: String) : FeedContentPart
}

/* AniList supports both img(URL) and sized forms such as img500(URL)/img50%(URL).
 * The old Feed regex required digits after "img", leaving the valid unsized form raw. */
private val feedMarkup = Regex(
    """(?is)(?:~~~)?img(?:\d+%?)?\((https?://[^)\s]+)\)(?:~~~)?|youtube\((https?://[^)\s]+)\)|webm\((https?://[^)\s]+)\)|\[([^\]]+)]\((https?://[^)\s]+)\)|<a\s+href=["']([^"']+)["']>(.*?)</a>|<a>(.*?)</a>|(https?://[^\s<>"\[\]~!]+)|<br\s*/?>"""
)

internal fun parseFeedContent(raw: String): List<FeedContentPart> {
    val parts = mutableListOf<FeedContentPart>()
    var cursor = 0
    for (match in feedMarkup.findAll(raw)) {
        if (match.range.first > cursor) {
            val plain = cleanFeedText(raw.substring(cursor, match.range.first))
            if (plain.isNotBlank()) parts += FeedContentPart.TextPart(plain)
        }
        val imageUrl = match.groups[1]?.value
        val youtubeUrl = match.groups[2]?.value
        val videoUrl = match.groups[3]?.value
        val markdownLabel = match.groups[4]?.value
        val markdownUrl = match.groups[5]?.value
        val htmlUrl = match.groups[6]?.value
        val htmlLabel = match.groups[7]?.value
        val bareAnchorLabel = match.groups[8]?.value
        val bareUrl = match.groups[9]?.value
        when {
            imageUrl != null -> parts += FeedContentPart.ImagePart(imageUrl)
            youtubeUrl != null -> parts += FeedContentPart.YouTubePart(youtubeUrl)
            videoUrl != null -> parts += FeedContentPart.VideoPart(videoUrl)
            markdownLabel != null && markdownUrl != null ->
                parts += FeedContentPart.LinkPart(cleanFeedText(markdownLabel), markdownUrl)
            htmlUrl != null ->
                parts += FeedContentPart.LinkPart(cleanFeedText(htmlLabel.orEmpty()), htmlUrl)
            bareAnchorLabel != null ->
                parts += FeedContentPart.TextPart(cleanFeedText(bareAnchorLabel))
            bareUrl != null -> parts += classifyBareUrl(bareUrl)
        }
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        val plain = cleanFeedText(raw.substring(cursor))
        if (plain.isNotBlank()) parts += FeedContentPart.TextPart(plain)
    }
    return parts
}

private fun classifyBareUrl(url: String): FeedContentPart {
    val uri = runCatching { Uri.parse(url) }.getOrNull()
    val path = uri?.path.orEmpty().lowercase()
    val host = uri?.host.orEmpty().lowercase()
    return when {
        host == "youtu.be" || host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") ->
            FeedContentPart.YouTubePart(url)
        path.endsWith(".gif") || path.endsWith(".png") || path.endsWith(".jpg") ||
            path.endsWith(".jpeg") || path.endsWith(".webp") || path.endsWith(".avif") ||
            path.endsWith(".bmp") || path.endsWith(".svg") ||
            (host == "media.discordapp.net" && path.contains("/attachments/")) ->
            FeedContentPart.ImagePart(url)
        path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".m3u8") ->
            FeedContentPart.VideoPart(url)
        else -> FeedContentPart.LinkPart(url, url)
    }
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
fun RykoActivityContent(raw: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val parts = remember(raw) { parseFeedContent(raw) }
    var expandedImage by remember(raw) { mutableStateOf<String?>(null) }

    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        parts.forEach { part ->
            when (part) {
                is FeedContentPart.TextPart -> Text(
                    part.value, style = MaterialTheme.typography.bodyLarge,
                    lineHeight = MaterialTheme.typography.bodyLarge.lineHeight
                )
                is FeedContentPart.LinkPart -> Text(
                    part.label.ifBlank { part.url }, color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.clickable { openUrl(part.url) }
                )
                is FeedContentPart.ImagePart -> AsyncImage(
                    model = part.url, contentDescription = "Post image or animated GIF",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)
                        .clip(RoundedCornerShape(12.dp)).clickable { expandedImage = part.url }
                )
                is FeedContentPart.YouTubePart -> {
                    val videoId = remember(part.url) { youtubeVideoId(part.url) }
                    val thumbnail = videoId?.let { "https://img.youtube.com/vi/$it/hqdefault.jpg" }
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { openUrl(part.url) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Box(Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 230.dp)) {
                            if (thumbnail != null) AsyncImage(
                                model = thumbnail, contentDescription = "YouTube thumbnail",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp, max = 230.dp)
                            )
                            Box(
                                Modifier.align(Alignment.Center).clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.78f))
                                    .padding(horizontal = 18.dp, vertical = 10.dp)
                            ) { Text("▶  Watch on YouTube", color = MaterialTheme.colorScheme.onPrimary) }
                        }
                    }
                }
                is FeedContentPart.VideoPart -> Surface(
                    modifier = Modifier.fillMaxWidth().clickable { openUrl(part.url) },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Text("▶  Open video", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    expandedImage?.let { imageUrl ->
        Dialog(onDismissRequest = { expandedImage = null }) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                AsyncImage(
                    model = imageUrl, contentDescription = "Full-screen post image or animated GIF",
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().padding(8.dp)
                )
            }
        }
    }
}

private fun youtubeVideoId(url: String): String? {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
    val host = uri.host?.lowercase().orEmpty()
    return when {
        host == "youtu.be" -> uri.lastPathSegment?.takeIf { it.isNotBlank() }
        host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") ->
            uri.getQueryParameter("v")
                ?: uri.pathSegments.firstOrNull { it == "embed" || it == "shorts" }
                    ?.let { marker -> uri.pathSegments.dropWhile { it != marker }.getOrNull(1) }
        else -> null
    }
}
