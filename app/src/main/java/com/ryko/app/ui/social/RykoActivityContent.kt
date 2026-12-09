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
import androidx.compose.ui.viewinterop.AndroidView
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
}

private val feedMarkup = Regex(
    """(?is)img(?:\d+%?)?\((https?://[^)]*)\)|youtube\((https?://[^)]*)\)|webm\((https?://[^)]*)\)|\[([^\]]+)]\((https?://[^)]+)\)|<a\s+href=["']([^"']+)["']>(.*?)</a>|https?://[^\s<>"\[\]]+|<br\s*/?>"""
)

private fun normalizeMediaUrl(raw: String): String = raw.trim()
    .replace(Regex("\\s+"), "")
    .replace(Regex("(?i)\\.pnj(?=($|[?#]))"), ".png")

private fun cleanFeedText(value: String): String = value
    .replace(Regex("(?i)<br\\s*/?>"), "\n")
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
            youtube != null -> parts += FeedContentPart.YouTubePart(normalizeMediaUrl(youtube))
            video != null -> parts += FeedContentPart.VideoPart(normalizeMediaUrl(video))
            markdownLabel != null && markdownUrl != null ->
                parts += FeedContentPart.LinkPart(cleanFeedText(markdownLabel), trimUrlPunctuation(markdownUrl))
            htmlUrl != null ->
                parts += FeedContentPart.LinkPart(cleanFeedText(htmlLabel.orEmpty()), trimUrlPunctuation(htmlUrl))
            bare != null -> {
                val url = trimUrlPunctuation(bare)
                parts += classifyBareUrl(url)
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

private fun classifyBareUrl(url: String): FeedContentPart {
    val uri = runCatching { Uri.parse(url) }.getOrNull()
    val path = uri?.path.orEmpty().lowercase()
    val host = uri?.host.orEmpty().lowercase()
    return when {
        host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com") ||
            host == "youtube-nocookie.com" || host.endsWith(".youtube-nocookie.com") ->
            FeedContentPart.YouTubePart(url)
        path.endsWith(".gif") || path.endsWith(".png") || path.endsWith(".jpg") ||
            path.endsWith(".jpeg") || path.endsWith(".webp") || path.endsWith(".avif") ||
            path.endsWith(".bmp") || path.endsWith(".svg") || path.endsWith(".apng") ||
            host == "media.discordapp.net" && path.contains("/attachments/") ||
            host == "i.imgur.com" || host.endsWith(".ibb.co") ->
            FeedContentPart.ImagePart(url)
        path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".m3u8") ||
            host.contains("streamable.com") && path.contains("/video/") ->
            FeedContentPart.VideoPart(url)
        else -> FeedContentPart.LinkPart(url, url)
    }
}

private data class RemotePreview(
    val title: String,
    val description: String,
    val imageUrl: String?,
    val siteName: String,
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
                .header("Accept", "text/html,application/xhtml+xml,image/avif,image/webp,*/*")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val type = response.header("Content-Type").orEmpty()
                if (!type.contains("text/html", true) && !type.contains("application/xhtml", true)) return@use null
                val html = response.body?.string()?.take(1_000_000).orEmpty()
                val document = Jsoup.parse(html, response.request.url.toString())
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
        val visible = match.value
        val offset = toString().indexOf(visible)
        if (offset >= 0) {
            addStringAnnotation("user", match.groupValues[1], offset, offset + visible.length)
            addStyle(SpanStyle(color = androidx.compose.ui.graphics.Color(0xFF9BC9B8), textDecoration = TextDecoration.Underline),
                offset, offset + visible.length)
        }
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
    var centered = false
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        value.lines().forEach { original ->
            val line = original.trimEnd()
            when {
                line.trim() == "[[RYKO_CENTER_START]]" -> centered = true
                line.trim() == "[[RYKO_CENTER_END]]" -> centered = false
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
                                textAlign = if (centered) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start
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
                    val thumbnail = videoId?.let { "https://img.youtube.com/vi/$it/${if (thumbnailFailed) "hqdefault" else "maxresdefault"}.jpg" }
                    Surface(
                        modifier = Modifier.fillMaxWidth().clickable { openUrl(part.url) },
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
    return androidx.compose.runtime.rememberSaveable(key) { mutableStateOf(false) }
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
            if (preview?.imageUrl != null) {
                AsyncImage(
                    model = preview?.imageUrl,
                    contentDescription = preview?.title ?: label,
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
