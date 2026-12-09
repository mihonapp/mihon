package com.ryko.app.ui.social

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ryko.app.data.anilist.AniListClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private sealed interface FeedContentPart {
    data class TextPart(val value: String) : FeedContentPart
    data class ImagePart(val url: String) : FeedContentPart
    data class LinkPart(val label: String, val url: String) : FeedContentPart
    data class YouTubePart(val url: String) : FeedContentPart
    data class VideoPart(val url: String) : FeedContentPart
    data class AniListMediaPart(val type: String, val id: Int, val url: String) : FeedContentPart
}

private val feedMarkup = Regex(
    """(?is)img(?:\d+%?)?\((https?://[^)]*)\)|youtube\(([^)]*)\)|(?:webm|mp4)\((https?://[^)]*)\)|\[([^\]]+)]\((https?://[^)]+)\)|<a\s+href=["']([^"']+)["']>(.*?)</a>|https?://[^\s<>"\[\]]+|<br\s*/?>"""
)

private fun normalizeMediaUrl(raw: String): String = raw.trim()
    .replace(Regex("\\s+"), "")
    .replace(Regex("(?i)\\.pnj(?=($|[?#]))"), ".png")

private fun cleanFeedText(value: String): String = value
    .replace(Regex("(?i)<br\\s*/?>"), "\n")
    .replace(Regex("""(?i)uid\s*\(\s*(@[A-Za-z0-9_]{2,})\s*\)"""), "$1")
    .replace(Regex("""(?i)<(div|p)[^>]*(?:align=["\x27](left|center|right|justify)["\x27]|text-align:\s*(left|center|right|justify))[^>]*>""")) { match -> "\n[[RYKO_ALIGN:" + match.groupValues[2].ifBlank { match.groupValues[3] }.lowercase() + "]]\n" }
    .replace(Regex("""(?i)</(div|p)>"""), "\n")
    .replace(Regex("(?i)<center[^>]*>"), "\n[[RYKO_CENTER_START]]\n")
    .replace(Regex("(?i)</center>"), "\n[[RYKO_CENTER_END]]\n")
    .replace(Regex("(?i)<h1[^>]*>"), "\n# ").replace(Regex("(?i)</h1>"), "\n")
    .replace(Regex("(?i)<h2[^>]*>"), "\n## ").replace(Regex("(?i)</h2>"), "\n")
    .replace(Regex("(?i)<h3[^>]*>"), "\n### ").replace(Regex("(?i)</h3>"), "\n")
    .replace(Regex("(?i)<(strong|b)[^>]*>"), "**").replace(Regex("(?i)</(strong|b)>"), "**")
    .replace(Regex("(?i)<(em|i)[^>]*>"), "_").replace(Regex("(?i)</(em|i)>"), "_")
    .replace(Regex("(?i)<(s|del)[^>]*>"), "~~").replace(Regex("(?i)</(s|del)>"), "~~")
    .replace(Regex("<[^>]*>"), "")
    .replace("&nbsp;", " ")
    .replace("&amp;", "&")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
    .replace("&quot;", "\"")
    .replace("&#39;", "'")
    .replace(Regex("~{2,}"), "~~")
    .trim()

private fun trimUrlPunctuation(value: String): String =
    value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}')

private fun parseFeedContent(raw: String): List<FeedContentPart> {
    val parts = mutableListOf<FeedContentPart>()
    var cursor = 0
    for (match in feedMarkup.findAll(raw)) {
        if (match.range.first > cursor) {
            val text = cleanFeedText(raw.substring(cursor, match.range.first))
            if (text.isNotBlank()) parts += FeedContentPart.TextPart(text)
        }
        val image = match.groups[1]?.value
        val youtube = match.groups[2]?.value
        val video = match.groups[3]?.value
        val markdownLabel = match.groups[4]?.value
        val markdownUrl = match.groups[5]?.value
        val htmlUrl = match.groups[6]?.value
        val htmlLabel = match.groups[7]?.value
        val bare = match.value.takeIf { image == null && youtube == null && video == null &&
            markdownLabel == null && htmlUrl == null && it.startsWith("http", true) }
        when {
            image != null -> parts += FeedContentPart.ImagePart(normalizeMediaUrl(image))
            youtube != null -> {
                val candidate = normalizeMediaUrl(youtube)
                val youtubeUrl = if (candidate.matches(Regex("^[A-Za-z0-9_-]{11}$"))) "https://www.youtube.com/watch?v=$candidate" else candidate
                parts += FeedContentPart.YouTubePart(youtubeUrl)
            }
            video != null -> parts += FeedContentPart.VideoPart(normalizeMediaUrl(video))
            markdownLabel != null && markdownUrl != null -> {
                val url = trimUrlPunctuation(markdownUrl)
                parts += anilistMediaTarget(url)
                    ?: FeedContentPart.LinkPart(cleanFeedText(markdownLabel), url)
            }
            htmlUrl != null -> {
                val url = trimUrlPunctuation(htmlUrl)
                parts += anilistMediaTarget(url)
                    ?: FeedContentPart.LinkPart(cleanFeedText(htmlLabel.orEmpty()), url)
            }
            bare != null -> {
                val url = trimUrlPunctuation(bare)
                parts += anilistMediaTarget(url) ?: classifyBareUrl(url)
            }
        }
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        val text = cleanFeedText(raw.substring(cursor))
        if (text.isNotBlank()) parts += FeedContentPart.TextPart(text)
    }
    return parts
}

private fun anilistMediaTarget(url: String): FeedContentPart.AniListMediaPart? {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
    val host = uri.host.orEmpty().lowercase().removePrefix("www.")
    if (host != "anilist.co") return null
    val segments = uri.pathSegments
    val type = when (segments.firstOrNull()?.lowercase()) {
        "anime" -> "ANIME"
        "manga" -> "MANGA"
        else -> return null
    }
    val id = segments.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 } ?: return null
    return FeedContentPart.AniListMediaPart(type, id, url)
}

private fun classifyBareUrl(url: String): FeedContentPart {
    val uri = runCatching { Uri.parse(url) }.getOrNull()
    val path = uri?.path.orEmpty().lowercase()
    val host = uri?.host.orEmpty().lowercase()
    val imageExtension = Regex(""".+\.(gif|png|jpe?g|webp|avif|bmp|svg|apng)(?:$|/)""").containsMatchIn(path)
    val videoExtension = Regex(""".+\.(mp4|webm|m3u8|mov|m4v)(?:$|/)""").containsMatchIn(path)
    val directImageHost = host == "i.imgur.com" || host == "i.ibb.co" ||
        host == "i.postimg.cc" || host == "images2.imgbox.com" ||
        host == "i.lensdump.com" || host == "imagebin.org" ||
        host == "live.staticflickr.com" || host == "upload.wikimedia.org" ||
        host == "lh3.googleusercontent.com" || host == "cdn.discordapp.com" ||
        host == "media.discordapp.net" || host == "pbs.twimg.com" ||
        host == "i.redd.it" || host == "vgy.me" || host == "upppix.com" ||
        host == "res.cloudinary.com" || host == "media.giphy.com" ||
        host.endsWith(".tenor.com") || host == "i.imgflip.com" ||
        host == "j.gifs.com" || host == "gifbin.com" ||
        host == "media.redgifs.com" || host == "cdn.kapwing.com" ||
        host == "media.tumblr.com" || host.endsWith(".tumblr.com")
    val directVideoHost = host == "video.twimg.com" ||
        host == "cdn.streamable.com" || host == "media.redgifs.com" ||
        host == "media1.tenor.com" || host == "giant.gfycat.com"
    return when {
        host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") ||
            host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com") ->
            FeedContentPart.YouTubePart(url)
        videoExtension || directVideoHost && (path.contains("/video/") || path.endsWith(".mp4") || path.endsWith(".webm")) ->
            FeedContentPart.VideoPart(url)
        imageExtension || directImageHost && (path.contains("/attachments/") || path.contains("/media/") ||
            path.contains("/upload/") || path.contains("/image") || host == "lh3.googleusercontent.com") ->
            FeedContentPart.ImagePart(url)
        else -> FeedContentPart.LinkPart(url, url)
    }
}

private data class RemotePreview(
    val title: String,
    val description: String,
    val imageUrl: String?,
    val siteName: String,
    val mediaUrl: String? = null,
    val mediaType: String? = null,
)

private object FeedLinkPreviewResolver {
    private val cache = ConcurrentHashMap<String, RemotePreview>()
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun resolve(rawUrl: String): RemotePreview? = withContext(Dispatchers.IO) {
        if (cache.containsKey(rawUrl)) return@withContext cache[rawUrl]
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return@withContext null
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme !in setOf("http", "https") || host.isBlank() ||
            host == "localhost" || host.endsWith(".local") ||
            host == "127.0.0.1" || host == "10.0.2.2") return@withContext null

        val preview = runCatching {
            val request = Request.Builder().url(rawUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/130 Mobile Safari/537.36")
                .header("Accept", "text/html,application/xhtml+xml,image/avif,image/webp,video/*,*/*")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val type = response.header("Content-Type").orEmpty().substringBefore(';').lowercase()
                val finalUrl = response.request.url.toString()
                if (type.startsWith("image/")) {
                    return@use RemotePreview(host, "", null, host.removePrefix("www."), finalUrl, "image")
                }
                if (type.startsWith("video/")) {
                    return@use RemotePreview(host, "", null, host.removePrefix("www."), finalUrl, "video")
                }
                if (type.startsWith("audio/")) {
                    return@use RemotePreview(host, "", null, host.removePrefix("www."), finalUrl, "audio")
                }
                if (!type.contains("text/html") && !type.contains("application/xhtml")) return@use null
                val html = response.body?.string()?.take(1_000_000).orEmpty()
                val document = Jsoup.parse(html, finalUrl)
                fun meta(vararg selectors: String): String? = selectors.firstNotNullOfOrNull { selector ->
                    document.selectFirst(selector)?.attr("content")?.takeIf { it.isNotBlank() }
                }
                val image = meta("meta[property=og:image]", "meta[name=twitter:image]", "meta[property=og:image:secure_url]")
                    ?.let { runCatching { response.request.url.resolve(it)?.toString() }.getOrNull() }
                val title = meta("meta[property=og:title]", "meta[name=twitter:title]")
                    ?: document.title().takeIf { it.isNotBlank() } ?: host
                val description = meta("meta[property=og:description]", "meta[name=description]", "meta[name=twitter:description]").orEmpty()
                val site = meta("meta[property=og:site_name]") ?: host.removePrefix("www.")
                RemotePreview(title, description, image, site)
            }
        }.getOrNull()
        if (preview != null) cache[rawUrl] = preview
        preview
    }
}

private fun markdownText(value: String) = buildAnnotatedString {
    val pattern = Regex("""(\*\*|__)(.+?)\1|(?<!\*)\*([^*\n]+)\*|_([^_\n]+)_|~~(.+?)~~|<u>(.+?)</u>""")
    var cursor = 0
    for (match in pattern.findAll(value)) {
        append(value.substring(cursor, match.range.first))
        val content = match.groups[2]?.value ?: match.groups[3]?.value
            ?: match.groups[4]?.value ?: match.groups[5]?.value ?: match.groups[6]?.value.orEmpty()
        val start = length
        append(content)
        val style = when {
            match.groups[2] != null -> SpanStyle(fontWeight = FontWeight.Bold)
            match.groups[3] != null || match.groups[4] != null ->
                SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
            match.groups[5] != null -> SpanStyle(textDecoration = TextDecoration.LineThrough)
            else -> SpanStyle(textDecoration = TextDecoration.Underline)
        }
        addStyle(style, start, length)
        cursor = match.range.last + 1
    }
    append(value.substring(cursor))
    Regex("""@([A-Za-z0-9_]{2,})""").findAll(toString()).forEach { match ->
        val start = match.range.first
        val end = match.range.last + 1
        addStringAnnotation("user", match.groupValues[1], start, end)
        addStyle(SpanStyle(color = androidx.compose.ui.graphics.Color(0xFF9BC9B8), textDecoration = TextDecoration.Underline), start, end)
    }
    Regex("""https?://[^\s]+""").findAll(toString()).forEach { match ->
        val url = trimUrlPunctuation(match.value)
        addStringAnnotation("url", url, match.range.first, match.range.last + 1)
        addStyle(SpanStyle(color = androidx.compose.ui.graphics.Color(0xFF82C9E8), textDecoration = TextDecoration.Underline),
            match.range.first, match.range.last + 1)
    }
}

@Composable
private fun RichTextBlock(
    value: String,
    onUserClick: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
) {
    var alignment = androidx.compose.ui.text.style.TextAlign.Start
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        value.lines().forEach { original ->
            val line = original.trimEnd()
            when {
                line.startsWith("[[RYKO_ALIGN:") && line.endsWith("]]") -> {
                    alignment = when (line.substringAfter("[[RYKO_ALIGN:").substringBefore("]]")) {
                        "left" -> androidx.compose.ui.text.style.TextAlign.Start
                        "center" -> androidx.compose.ui.text.style.TextAlign.Center
                        "right" -> androidx.compose.ui.text.style.TextAlign.End
                        "justify" -> androidx.compose.ui.text.style.TextAlign.Justify
                        else -> androidx.compose.ui.text.style.TextAlign.Start
                    }
                }
                line.isBlank() -> androidx.compose.foundation.layout.Spacer(Modifier.padding(vertical = 2.dp))
                line.trim() == "---" -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                else -> {
                    val headingLevel = when {
                        line.startsWith("### ") -> 3
                        line.startsWith("## ") -> 2
                        line.startsWith("# ") -> 1
                        else -> 0
                    }
                    val numbered = Regex("^\\s*(\\d+\\.)\\s+(.*)$").matchEntire(line)
                    val bullet = Regex("^\\s*[-*]\\s+(.*)$").matchEntire(line)
                    val quote = line.trimStart().startsWith("> ")
                    val content = when {
                        headingLevel > 0 -> line.drop(headingLevel + 1)
                        numbered != null -> numbered.groupValues[2]
                        bullet != null -> bullet.groupValues[1]
                        quote -> line.trimStart().removePrefix("> ")
                        else -> line
                    }
                    val annotated = remember(content) { markdownText(content) }
                    val style = when (headingLevel) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        3 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.bodyLarge
                    }
                    val textContent: @Composable () -> Unit = {
                        ClickableText(
                            text = annotated,
                            style = style.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (headingLevel > 0) FontWeight.Bold else style.fontWeight,
                                lineHeight = style.lineHeight,
                                textAlign = alignment
                            ),
                            onClick = { offset ->
                                annotated.getStringAnnotations("user", offset, offset).firstOrNull()?.let { onUserClick(it.item) }
                                    ?: annotated.getStringAnnotations("url", offset, offset).firstOrNull()?.let { onOpenUrl(it.item) }
                            }
                        )
                    }
                    when {
                        numbered != null -> androidx.compose.foundation.layout.Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(numbered.groupValues[1], style = style, fontWeight = FontWeight.SemiBold)
                            Box(Modifier.weight(1f)) { textContent() }
                        }
                        bullet != null -> androidx.compose.foundation.layout.Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text("•", style = style)
                            Box(Modifier.weight(1f)) { textContent() }
                        }
                        quote -> Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(8.dp)
                        ) { Box(Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) { textContent() } }
                        else -> Box(Modifier.fillMaxWidth()) { textContent() }
                    }
                }
            }
        }
    }
}

@Composable
fun RykoActivityContent(
    raw: String,
    modifier: Modifier = Modifier,
    onUserClick: (String) -> Unit = {},
    onMediaClick: (String, Int) -> Unit = { _, _ -> },
    collapsed: Boolean = true,
) {
    val context = LocalContext.current
    val parts = remember(raw) { parseFeedContent(raw) }
    var expandedImage by remember(raw) { mutableStateOf<String?>(null) }
    var expandedText by rememberSaveableText(raw)
    val isLong = raw.length > 420 || parts.size > 5
    val shownParts = remember(parts, expandedText) {
        if (!isLong || expandedText) parts else {
            var budget = 380
            buildList {
                for (part in parts) {
                    if (budget <= 0) break
                    when (part) {
                        is FeedContentPart.TextPart -> {
                            val value = part.value
                            if (value.length > budget) add(FeedContentPart.TextPart(value.take(budget).substringBeforeLast(' ', value.take(budget)) + "…"))
                            else add(part)
                            budget -= value.length
                        }
                        else -> { add(part); budget -= 160 }
                    }
                }
            }
        }
    }

    fun openUrl(url: String) {
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        val host = uri?.host.orEmpty().lowercase()
        val segments = uri?.pathSegments.orEmpty()
        if (host == "anilist.co" || host == "www.anilist.co") {
            when (segments.firstOrNull()) {
                "user" -> segments.getOrNull(1)?.let(onUserClick)
                "anime" -> segments.getOrNull(1)?.toIntOrNull()?.let { onMediaClick("anime", it) }
                "manga" -> segments.getOrNull(1)?.toIntOrNull()?.let { onMediaClick("manga", it) }
                else -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            }
        } else {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        }
    }

    Column(modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        shownParts.forEach { part ->
            when (part) {
                is FeedContentPart.TextPart -> RichTextBlock(
                    value = part.value,
                    onUserClick = onUserClick,
                    onOpenUrl = ::openUrl
                )
                is FeedContentPart.LinkPart -> RemoteLinkPreview(
                    label = part.label,
                    url = part.url,
                    onOpen = { openUrl(part.url) }
                )
                is FeedContentPart.AniListMediaPart -> AniListMediaPreview(
                    type = part.type,
                    id = part.id,
                    onOpen = { onMediaClick(part.type.lowercase(), part.id) }
                )
                is FeedContentPart.ImagePart -> AsyncImage(
                    model = part.url,
                    contentDescription = "Post image or animated GIF",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp)
                        .clip(RoundedCornerShape(14.dp)).clickable { expandedImage = part.url }
                )
                is FeedContentPart.YouTubePart -> {
                    val videoId = remember(part.url) { youtubeVideoId(part.url) }
                    var thumbnailFailed by remember(videoId) { mutableStateOf(false) }
                    var playInline by remember(videoId) { mutableStateOf(false) }
                    val thumbnail = videoId?.let { id ->
                        "https://img.youtube.com/vi/" + id + "/" + (if (thumbnailFailed) "hqdefault" else "maxresdefault") + ".jpg"
                    }
                    if (playInline && videoId != null) {
                        InlineYouTubePlayer(videoId = videoId, onClose = { playInline = false })
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (videoId != null) playInline = true else openUrl(part.url)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                                if (thumbnail != null) AsyncImage(
                                    model = thumbnail, contentDescription = "YouTube video thumbnail",
                                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                                    onState = { state -> if (state is coil3.compose.AsyncImagePainter.State.Error) thumbnailFailed = true }
                                )
                                Surface(
                                    Modifier.align(Alignment.Center),
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.82f)
                                ) { Text("▶", Modifier.padding(horizontal = 20.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.onPrimary) }
                            }
                        }
                    }
                }
                is FeedContentPart.VideoPart -> InlineFeedVideo(part.url)
            }
        }
        if (isLong) {
            TextButton(onClick = { expandedText = !expandedText }, modifier = Modifier.align(Alignment.Start)) {
                Text(if (expandedText) "Show less" else "Read more")
            }
        }
    }

    expandedImage?.let { imageUrl ->
        Dialog(onDismissRequest = { expandedImage = null }) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                AsyncImage(
                    model = imageUrl, contentDescription = "Expanded post image or GIF",
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().padding(8.dp)
                )
            }
        }
    }
}

@Composable
private fun rememberSaveableText(key: String): androidx.compose.runtime.MutableState<Boolean> {
    return rememberSaveable(key) { mutableStateOf(false) }
}

@Composable
private fun AniListMediaPreview(type: String, id: Int, onOpen: () -> Unit) {
    var media by remember(type, id) { mutableStateOf<com.ryko.app.data.anilist.AniMedia?>(null) }
    var failed by remember(type, id) { mutableStateOf(false) }
    LaunchedEffect(type, id) {
        try {
            media = AniListClient.media(id).first
            failed = media == null
        } catch (error: kotlinx.coroutines.CancellationException) {
            throw error
        } catch (_: Exception) {
            failed = true
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!media?.cover.isNullOrBlank()) {
                AsyncImage(
                    model = media?.cover, contentDescription = media?.title ?: "AniList cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.heightIn(min = 104.dp, max = 118.dp).aspectRatio(0.70f).clip(RoundedCornerShape(10.dp))
                )
            } else {
                Surface(Modifier.heightIn(min = 104.dp, max = 118.dp).aspectRatio(0.70f), shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Box(contentAlignment = Alignment.Center) { Text(if (failed) "AniList" else "…", style = MaterialTheme.typography.labelMedium) }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(media?.title ?: if (failed) "AniList title unavailable" else "Loading AniList title…",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 3)
                Text(listOfNotNull(media?.type?.takeIf { it.isNotBlank() } ?: type,
                    media?.format?.takeIf { it.isNotBlank() }, media?.year?.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("AniList · #$id", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun RemoteLinkPreview(label: String, url: String, onOpen: () -> Unit) {
    var preview by remember(url) { mutableStateOf<RemotePreview?>(null) }
    var loaded by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        preview = FeedLinkPreviewResolver.resolve(url)
        loaded = true
    }
    val host = remember(url) { Uri.parse(url).host.orEmpty().removePrefix("www.") }
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            when (preview?.mediaType) {
                "image" -> AsyncImage(
                    model = preview?.mediaUrl, contentDescription = preview?.title ?: label,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(10.dp))
                )
                "video" -> InlineFeedVideo(preview?.mediaUrl.orEmpty())
                else -> if (preview?.imageUrl != null) AsyncImage(
                    model = preview?.imageUrl, contentDescription = preview?.title ?: label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(10.dp))
                )
            }
            Text(preview?.title ?: label.ifBlank { url }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2)
            if (!preview?.description.isNullOrBlank()) {
                Text(preview?.description.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3)
            }
            Text(preview?.siteName ?: host, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            if (!loaded) Text("Loading preview…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InlineYouTubePlayer(videoId: String, onClose: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var playerView by remember(videoId) { mutableStateOf<YouTubePlayerView?>(null) }
    var player by remember(videoId) { mutableStateOf<YouTubePlayer?>(null) }
    DisposableEffect(lifecycleOwner, videoId) {
        onDispose {
            player?.pause()
            playerView?.let { view ->
                lifecycleOwner.lifecycle.removeObserver(view)
                view.release()
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
            TextButton(onClick = onClose) { Text("Close player") }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)),
            factory = { ctx ->
                YouTubePlayerView(ctx).apply {
                    playerView = this
                    enableAutomaticInitialization = false
                    lifecycleOwner.lifecycle.addObserver(this)
                    val options = IFramePlayerOptions.Builder(ctx).controls(1).fullscreen(0).autoplay(0).build()
                    initialize(object : AbstractYouTubePlayerListener() {
                        override fun onReady(youTubePlayer: YouTubePlayer) {
                            player = youTubePlayer
                            youTubePlayer.loadVideo(videoId, 0f)
                        }
                    }, options)
                }
            },
            update = { view -> if (playerView !== view) playerView = view }
        )
    }
}

@Composable
private fun InlineFeedVideo(url: String) {
    val context = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            playWhenReady = false
            prepare()
        }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                this.player = player
                useController = true
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            }
        },
        update = { it.player = player },
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(14.dp))
    )
}

private fun youtubeVideoId(url: String): String? {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
    val host = uri.host?.lowercase().orEmpty()
    return when {
        host == "youtu.be" -> uri.lastPathSegment?.takeIf { it.isNotBlank() }
        host == "youtube.com" || host.endsWith(".youtube.com") ||
            host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com") ->
            uri.getQueryParameter("v")
                ?: uri.pathSegments.firstOrNull { it == "embed" || it == "shorts" }
                    ?.let { marker -> uri.pathSegments.dropWhile { it != marker }.getOrNull(1) }
        else -> null
    }
}
