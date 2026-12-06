package com.ryko.app.data.news

import android.content.Context
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.StringReader
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Date
import java.util.Locale
import java.net.URI
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import com.rometools.modules.mediarss.MediaEntryModule
import com.rometools.modules.mediarss.MediaModule
import com.rometools.modules.mediarss.types.UrlReference
import com.rometools.rome.feed.synd.SyndEntry
import com.rometools.rome.io.SyndFeedInput

data class RykoNewsProvider(
    val name: String,
    val url: String,
    val category: String
)

data class NewsRefreshReport(
    val checked: Int,
    val updated: Int,
    val unchanged: Int,
    val failed: Int
)

class RykoNewsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val dao = RykoNewsDatabase.get(appContext).newsDao()
    private val refreshMutex get() = sharedRefreshMutex
    private val client get() = sharedHttpClient(appContext)
    private val imageResolver = NewsImageResolver()
    private val imageResolveSemaphore = Semaphore(2)

    val providers = listOf(
        RykoNewsProvider("Anime News Network", "https://www.animenewsnetwork.com/news/rss.xml?ann-edition=us", "Anime"),
        RykoNewsProvider("Crunchyroll News", "https://cr-news-api-service.prd.crunchyrollsvc.com/v1/en-US/rss", "Anime"),
        RykoNewsProvider("Anime Corner", "https://animecorner.me/feed/", "Anime"),
        RykoNewsProvider("MyAnimeList", "https://myanimelist.net/rss/news.xml", "Anime"),
        RykoNewsProvider("Manga Mogura", "https://mangamogura.com/feed/", "Manga")
    )

    fun observeLatest(limit: Int = 200) = dao.observeLatest(limit)

    fun pagedArticles(category: String, query: String): Flow<PagingData<NewsArticleEntity>> =
        Pager(
            config = PagingConfig(
                pageSize = 12,
                initialLoadSize = 12,
                prefetchDistance = 4,
                enablePlaceholders = false
            ),
            pagingSourceFactory = { dao.pagingArticles(category, query) }
        ).flow

    fun pagedBookmarkedArticles(category: String, query: String): Flow<PagingData<NewsArticleEntity>> =
        Pager(
            config = PagingConfig(
                pageSize = 12,
                initialLoadSize = 12,
                prefetchDistance = 4,
                enablePlaceholders = false
            ),
            pagingSourceFactory = { dao.pagingBookmarkedArticles(category, query) }
        ).flow

    fun observeBookmarks() = dao.observeBookmarks()

    suspend fun resolveArticleImage(
        article: NewsArticleEntity,
        failedImageUrl: String? = null
    ): String? = imageResolveSemaphore.withPermit {
        withContext(Dispatchers.IO) {
            val resolved = imageResolver.resolve(article.url, article.imageUrl, failedImageUrl)
            if (!resolved.isNullOrBlank() && resolved != article.imageUrl) {
                dao.updateArticleImage(article.url, resolved)
            }
            resolved
        }
    }

    fun observeBookmarkedArticles() = dao.observeBookmarkedArticles()

    suspend fun migrateLegacyBookmarks() = withContext(Dispatchers.IO) {
        val preferences = appContext.getSharedPreferences("ryko_news", Context.MODE_PRIVATE)
        val legacy = preferences.getStringSet("bookmarks", emptySet()).orEmpty().toSet()
        legacy.forEach { dao.saveBookmark(NewsBookmarkEntity(it, System.currentTimeMillis())) }
        if (legacy.isNotEmpty()) preferences.edit().remove("bookmarks").apply()
    }

    suspend fun getPage(limit: Int, offset: Int) = withContext(Dispatchers.IO) {
        dao.getPage(limit.coerceIn(1, 30), offset.coerceAtLeast(0))
    }

    suspend fun setBookmarked(url: String, saved: Boolean) = withContext(Dispatchers.IO) {
        if (saved) dao.saveBookmark(NewsBookmarkEntity(url, System.currentTimeMillis()))
        else dao.deleteBookmark(url)
    }

    suspend fun refreshPriority(force: Boolean = false): NewsRefreshReport =
        refreshProviders(providers.take(2), force)

    suspend fun refreshRemaining(force: Boolean = false): NewsRefreshReport =
        refreshProviders(providers.drop(2), force)

    suspend fun refreshProviderAt(index: Int, force: Boolean = false): NewsRefreshReport {
        val provider = providers.getOrNull(index)
            ?: return NewsRefreshReport(checked = 0, updated = 0, unchanged = 0, failed = 0)
        return refreshProviders(listOf(provider), force)
    }

    suspend fun refreshAll(force: Boolean = false): NewsRefreshReport {
        val first = refreshPriority(force)
        val second = refreshRemaining(force)
        return NewsRefreshReport(
            checked = first.checked + second.checked,
            updated = first.updated + second.updated,
            unchanged = first.unchanged + second.unchanged,
            failed = first.failed + second.failed
        )
    }

    private suspend fun refreshProviders(
        selected: List<RykoNewsProvider>,
        force: Boolean
    ): NewsRefreshReport = refreshMutex.withLock {
        val semaphore = Semaphore(2)
        val results = coroutineScope {
            selected.map { provider ->
                async(Dispatchers.IO) {
                    semaphore.withPermit { refreshOne(provider, force) }
                }
            }.awaitAll()
        }
        withContext(Dispatchers.IO) {
            dao.deleteOldUnbookmarked(System.currentTimeMillis() - RETENTION_MS)
        }
        NewsRefreshReport(
            checked = results.size,
            updated = results.count { it == FeedResult.UPDATED },
            unchanged = results.count { it == FeedResult.UNCHANGED },
            failed = results.count { it == FeedResult.FAILED }
        )
    }

    private suspend fun refreshOne(provider: RykoNewsProvider, force: Boolean): FeedResult {
        val now = System.currentTimeMillis()
        val previous = dao.getFeedState(provider.url)
        if (!force && previous != null) {
            if (now < previous.nextRefreshAt) return FeedResult.SKIPPED
            if (previous.lastSuccessAt > 0L && now - previous.lastSuccessAt < FOREGROUND_FRESH_MS) {
                return FeedResult.SKIPPED
            }
        }

        val attempted = (previous ?: NewsFeedStateEntity(provider.url, provider.name)).copy(
            lastAttemptAt = now,
            lastError = null
        )
        dao.upsertFeedState(attempted)

        return try {
            val requestBuilder = Request.Builder()
                .url(provider.url)
                .header("User-Agent", "RykoAndroid/1.0 (RSS reader)")
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            // A user-requested refresh must download the feed again so newly supported
            // metadata (especially article thumbnails) is backfilled into existing rows.
            if (!force) {
                previous?.etag?.takeIf { it.isNotBlank() }?.let { requestBuilder.header("If-None-Match", it) }
                previous?.lastModified?.takeIf { it.isNotBlank() }?.let { requestBuilder.header("If-Modified-Since", it) }
            }

            client.newCall(requestBuilder.build()).execute().use { response ->
                val etag = response.header("ETag") ?: previous?.etag
                val modified = response.header("Last-Modified") ?: previous?.lastModified
                if (response.code == 304) {
                    dao.upsertFeedState(attempted.copy(
                        etag = etag,
                        lastModified = modified,
                        lastSuccessAt = now,
                        nextRefreshAt = now + FOREGROUND_FRESH_MS,
                        consecutiveFailures = 0,
                        lastError = null
                    ))
                    FeedResult.UNCHANGED
                } else {
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val xml = response.body?.string().orEmpty()
                    if (xml.isBlank()) throw IOException("Empty feed response")
                    val parsed = parseFeed(provider, xml, now)
                    if (parsed.isEmpty()) throw IOException("Feed contained no readable articles")
                    val articlesWithCachedImages = parsed.map { article ->
                        if (!article.imageUrl.isNullOrBlank()) article
                        else article.copy(imageUrl = dao.getArticleByUrl(article.url)?.imageUrl)
                    }
                    dao.upsertArticles(articlesWithCachedImages)
                    dao.upsertFeedState(attempted.copy(
                        etag = etag,
                        lastModified = modified,
                        lastSuccessAt = now,
                        nextRefreshAt = now + FOREGROUND_FRESH_MS,
                        consecutiveFailures = 0,
                        lastError = null
                    ))
                    FeedResult.UPDATED
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val failures = (previous?.consecutiveFailures ?: 0) + 1
            val backoff = (FOREGROUND_FRESH_MS * (1L shl (failures - 1).coerceIn(0, 5)))
                .coerceAtMost(BACKGROUND_REFRESH_MS)
            dao.upsertFeedState(attempted.copy(
                consecutiveFailures = failures,
                nextRefreshAt = now + backoff,
                lastError = error.message?.take(180) ?: error.javaClass.simpleName
            ))
            FeedResult.FAILED
        }
    }

    private fun parseFeed(
        provider: RykoNewsProvider,
        xml: String,
        fetchedAt: Long
    ): List<NewsArticleEntity> {
        // ROME handles RSS, Atom and namespaced Media RSS consistently. It also exposes
        // media:content, media:thumbnail and enclosure metadata as typed fields.
        val feed = StringReader(xml).use { reader ->
            SyndFeedInput().apply { isPreserveWireFeed = true }.build(reader)
        }

        return feed.entries.mapNotNull { entry ->
            val rawArticleUrl = entry.link?.trim().orEmpty()
            val articleUrl = normalizeArticleUrl(rawArticleUrl, provider.url)
            val title = entry.title?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
            if (title.isBlank() || articleUrl.isBlank()) return@mapNotNull null

            val descriptionHtml = entry.description?.value.orEmpty()
            val contentHtml = entry.contents
                .mapNotNull { it.value?.takeIf(String::isNotBlank) }
                .joinToString("\n")
            val imageUrl = findMediaImage(entry, articleUrl)
                .ifBlank { extractEmbeddedImage(contentHtml, articleUrl) }
                .ifBlank { extractEmbeddedImage(descriptionHtml, articleUrl) }

            val summarySource = descriptionHtml.ifBlank { contentHtml }
            val cleanSummary = summarySource
                .replace(Regex("<[^>]*>"), " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(240)

            val published = entry.publishedDate ?: entry.updatedDate ?: Date(fetchedAt)
            NewsArticleEntity(
                url = articleUrl,
                title = title.take(240),
                summary = cleanSummary,
                source = provider.name,
                category = provider.category,
                feedUrl = provider.url,
                imageUrl = imageUrl.takeIf(String::isNotBlank),
                publishedAt = published.time,
                publishedLabel = published.toString().take(80),
                fetchedAt = fetchedAt
            )
        }.distinctBy { it.url }
    }

    private fun normalizeArticleUrl(value: String, baseUrl: String): String {
        val raw = value.trim().replace("&amp;", "&")
        val candidate = when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("https://", ignoreCase = true) ||
                raw.startsWith("http://", ignoreCase = true) -> raw
            raw.isNotBlank() -> runCatching { URI(baseUrl).resolve(raw).toString() }.getOrDefault("")
            else -> ""
        }
        return candidate.takeIf {
            (it.startsWith("https://", ignoreCase = true) ||
                it.startsWith("http://", ignoreCase = true)) && it.length <= 2048
        }.orEmpty()
    }

    private fun findMediaImage(entry: SyndEntry, articleUrl: String): String {
        val mediaModule = entry.getModule(MediaModule.URI) as? MediaEntryModule
        if (mediaModule != null) {
            // Prefer a full-size image in media:content before using a thumbnail.
            // Some publishers omit medium="image" even when media:content
            // contains a real image. Prefer explicitly labelled images, then inspect
            // remaining media URLs for common image extensions.
            val mediaContentUrls = mediaModule.mediaContents
                .asSequence()
                .sortedBy { if (it.medium.equals("image", ignoreCase = true)) 0 else 1 }
                .mapNotNull { content ->
                    (content.reference as? UrlReference)?.url?.toString()
                }
                .toList()
            val mediaContentUrl = mediaContentUrls.firstOrNull { candidate ->
                val path = candidate.substringBefore('?').lowercase(Locale.ROOT)
                path.endsWith(".jpg") || path.endsWith(".jpeg") ||
                    path.endsWith(".png") || path.endsWith(".webp") ||
                    path.endsWith(".avif")
            } ?: mediaContentUrls.firstOrNull {
                mediaModule.mediaContents.any { content ->
                    content.medium.equals("image", ignoreCase = true) &&
                        (content.reference as? UrlReference)?.url?.toString() == it
                }
            }
            normalizeImageUrl(mediaContentUrl.orEmpty(), articleUrl)
                .takeIf(String::isNotBlank)
                ?.let { return it }

            val thumbnailUrl = buildList {
                addAll(mediaModule.metadata.thumbnail)
                mediaModule.mediaGroups.forEach { addAll(it.metadata.thumbnail) }
                mediaModule.mediaContents.forEach { addAll(it.metadata.thumbnail) }
            }.firstOrNull()?.url?.toString()

            normalizeImageUrl(thumbnailUrl.orEmpty(), articleUrl)
                .takeIf(String::isNotBlank)
                ?.let { return it }
        }

        val enclosureUrl = entry.enclosures
            ?.firstOrNull { it.type?.startsWith("image", ignoreCase = true) == true }
            ?.url
        return normalizeImageUrl(enclosureUrl.orEmpty(), articleUrl)
    }

    private fun normalizeImageUrl(value: String, baseUrl: String? = null): String {
        val raw = firstSrcsetUrl(value)
            .trim()
            .replace("&amp;", "&")
            .replace("&#38;", "&")
            .trim('"', '\'')

        if (raw.isBlank() || raw.startsWith("data:", ignoreCase = true)) return ""

        val candidate = when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("https://", ignoreCase = true) -> raw
            raw.startsWith("http://", ignoreCase = true) ->
                "https://" + raw.substringAfter("://")
            baseUrl != null -> runCatching { URI(baseUrl).resolve(raw).toString() }.getOrDefault("")
            else -> ""
        }

        return candidate.takeIf {
            (it.startsWith("https://", ignoreCase = true) ||
                it.startsWith("http://", ignoreCase = true)) &&
                it.length <= 2048 &&
                !it.any(Char::isWhitespace)
        }.orEmpty()
    }

    private fun firstSrcsetUrl(value: String): String {
        val raw = value.trim()
        if (!raw.contains(',') || raw.startsWith("data:", ignoreCase = true)) {
            return raw.replace(Regex("""\s+\d+(?:\.\d+)?[wx]$"""), "").trim()
        }
        return raw.split(',')
            .mapNotNull { candidate ->
                val parts = candidate.trim().split(Regex("""\s+"""), limit = 2)
                val url = parts.firstOrNull()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val descriptor = parts.getOrNull(1).orEmpty()
                val width = descriptor.removeSuffix("w").toIntOrNull()
                    ?: descriptor.removeSuffix("x").toDoubleOrNull()?.times(1000)?.toInt()
                    ?: 0
                url to width
            }
            .maxByOrNull { it.second }
            ?.first
            .orEmpty()
    }

    private fun extractEmbeddedImage(html: String, articleUrl: String): String {
        val imageTags = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
        val attributePattern = Regex("""([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*["']([^"']*)["']""")
        val preferredAttributes = listOf(
            "data-src",
            "data-lazy-src",
            "data-original",
            "data-original-src",
            "data-srcset",
            "srcset",
            "src"
        )

        for (tag in imageTags.findAll(html)) {
            val attributes = attributePattern.findAll(tag.value).associate {
                it.groupValues[1].lowercase(Locale.ROOT) to it.groupValues[2].trim()
            }
            for (name in preferredAttributes) {
                val raw = attributes[name].orEmpty()
                if (raw.isBlank()) continue
                val normalized = normalizeImageUrl(raw, articleUrl)
                if (normalized.isNotBlank()) return normalized
            }
        }
        return ""
    }

    private fun parsePublishedAt(value: String, fallback: Long): Long {
        if (value.isBlank()) return fallback
        runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()?.let { return it }
        runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()?.let { return it }
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "yyyy-MM-dd'T'HH:mm:ssZ",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (pattern in patterns) {
            runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(value)?.time
            }.getOrNull()?.let { return it }
        }
        return fallback
    }

    private enum class FeedResult { UPDATED, UNCHANGED, SKIPPED, FAILED }

    companion object {
        const val FOREGROUND_FRESH_MS = 15L * 60L * 1000L
        const val BACKGROUND_REFRESH_MS = 6L * 60L * 60L * 1000L
        private const val RETENTION_MS = 30L * 24L * 60L * 60L * 1000L
        private val sharedRefreshMutex = Mutex()

        @Volatile
        private var sharedClient: OkHttpClient? = null

        private fun sharedHttpClient(context: Context): OkHttpClient =
            sharedClient ?: synchronized(this) {
                sharedClient ?: OkHttpClient.Builder()
                    .cache(Cache(context.cacheDir.resolve("ryko-http-news"), 20L * 1024L * 1024L))
                    .connectTimeout(5, TimeUnit.SECONDS)
                    .readTimeout(8, TimeUnit.SECONDS)
                    .callTimeout(10, TimeUnit.SECONDS)
                    .build()
                    .also { sharedClient = it }
            }
    }
}
