package com.ryko.app.data.news

import android.content.Context
import android.util.Xml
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
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Date
import java.util.Locale
import java.net.URI
import java.util.TimeZone
import java.util.concurrent.TimeUnit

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
                    dao.upsertArticles(parsed)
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
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(xml.reader())
        val articles = mutableListOf<NewsArticleEntity>()
        var insideItem = false
        var title = ""
        var link = ""
        var summary = ""
        var imageMarkup = ""
        val nestedImageCandidates = mutableListOf<String>()
        var mediaContentImage = ""
        var mediaThumbnailImage = ""
        var enclosureImage = ""
        var imageElementUrl = ""
        var imageUrl = ""
        var date = ""
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    if (tag == "item" || tag == "entry") {
                        insideItem = true
                        title = ""
                        link = ""
                        summary = ""
                        imageMarkup = ""
                        nestedImageCandidates.clear()
                        mediaContentImage = ""
                        mediaThumbnailImage = ""
                        enclosureImage = ""
                        imageElementUrl = ""
                        imageUrl = ""
                        date = ""
                    } else if (insideItem) {
                        when (tag) {
                            "thumbnail" -> {
                                mediaThumbnailImage = mediaThumbnailImage.ifBlank {
                                    parser.getAttributeValue(null, "url")
                                        ?: parser.getAttributeValue(null, "href")
                                        ?: parser.getAttributeValue(null, "src")
                                        ?: ""
                                }
                            }
                            "content" -> {
                                val candidate = parser.getAttributeValue(null, "url")
                                    ?: parser.getAttributeValue(null, "href")
                                    ?: parser.getAttributeValue(null, "src")
                                val mediaType = parser.getAttributeValue(null, "type").orEmpty()
                                val medium = parser.getAttributeValue(null, "medium").orEmpty()
                                if (!candidate.isNullOrBlank() &&
                                    (medium.equals("image", ignoreCase = true) ||
                                        mediaType.startsWith("image", ignoreCase = true))
                                ) {
                                    mediaContentImage = candidate
                                } else if (candidate.isNullOrBlank()) {
                                    // Atom feeds commonly put HTML/CDATA inside <content>.
                                    // Read its body so lazy-loaded <img> attributes can be found.
                                    val elementContent = readElementText(parser) { imageCandidate ->
                                        nestedImageCandidates += imageCandidate
                                    }.trim()
                                    if (summary.isBlank()) summary = elementContent
                                    if (elementContent.isNotBlank()) imageMarkup += "\n" + elementContent
                                }
                            }
                            "enclosure" -> {
                                val candidate = parser.getAttributeValue(null, "url")
                                    ?: parser.getAttributeValue(null, "href")
                                val mediaType = parser.getAttributeValue(null, "type").orEmpty()
                                if (!candidate.isNullOrBlank() && mediaType.startsWith("image", ignoreCase = true)) {
                                    enclosureImage = candidate
                                }
                            }
                            "title" -> if (title.isBlank()) title = readElementText(parser).trim()
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                    ?: parser.getAttributeValue("http://www.w3.org/1999/xlink", "href")
                                val relation = parser.getAttributeValue(null, "rel").orEmpty()
                                val mediaType = parser.getAttributeValue(null, "type").orEmpty()
                                if (!href.isNullOrBlank()) {
                                    if (relation.equals("enclosure", ignoreCase = true) &&
                                        mediaType.startsWith("image", ignoreCase = true)
                                    ) {
                                        enclosureImage = href
                                    } else if (relation.isBlank() ||
                                        relation.equals("alternate", ignoreCase = true) ||
                                        link.isBlank()
                                    ) {
                                        link = href
                                    }
                                } else if (link.isBlank()) {
                                    link = readElementText(parser).trim()
                                }
                            }
                            "image" -> {
                                imageElementUrl = imageElementUrl.ifBlank {
                                    parser.getAttributeValue(null, "href")
                                        ?: parser.getAttributeValue(null, "url")
                                        ?: parser.getAttributeValue(null, "src")
                                        ?: ""
                                }
                            }
                            "description", "summary", "content", "encoded" -> {
                                val elementContent = readElementText(parser) { candidate ->
                                    nestedImageCandidates += candidate
                                }.trim()
                                if (summary.isBlank()) summary = elementContent
                                if (elementContent.isNotBlank()) imageMarkup += "\n" + elementContent
                            }
                            "pubdate", "published", "updated", "date" -> {
                                if (date.isBlank()) date = readElementText(parser).trim()
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase(Locale.ROOT)
                    if (tag == "item" || tag == "entry") {
                        val cleanUrl = link.trim()
                        if (title.isNotBlank() && cleanUrl.startsWith("http")) {
                            // Prefer the full media:content image over media:thumbnail.
                            // Some feeds list the small thumbnail first; selecting the first
                            // media URL can choose a tiny/invalid preview.
                            imageUrl = normalizeImageUrl(mediaContentImage, cleanUrl)
                                .ifBlank { normalizeImageUrl(mediaThumbnailImage, cleanUrl) }
                                .ifBlank { normalizeImageUrl(enclosureImage, cleanUrl) }
                                .ifBlank { normalizeImageUrl(imageElementUrl, cleanUrl) }

                            // Some publishers put the real image in lazy-load attributes or srcset.
                            if (imageUrl.isBlank()) {
                                imageUrl = nestedImageCandidates.firstNotNullOfOrNull { candidate ->
                                    normalizeImageUrl(candidate, cleanUrl).takeIf { it.isNotBlank() }
                                }.orEmpty()
                            }
                            if (imageUrl.isBlank()) {
                                imageUrl = extractEmbeddedImage(imageMarkup, cleanUrl)
                            }
                            val cleanSummary = summary
                                .replace(Regex("<[^>]*>"), " ")
                                .replace("&nbsp;", " ")
                                .replace("&amp;", "&")
                                .replace(Regex("\\s+"), " ")
                                .trim()
                                .take(240)
                            val published = parsePublishedAt(date, fetchedAt)
                            articles += NewsArticleEntity(
                                url = cleanUrl,
                                title = title.replace(Regex("\\s+"), " ").take(240),
                                summary = cleanSummary,
                                source = provider.name,
                                category = provider.category,
                                feedUrl = provider.url,
                                imageUrl = imageUrl.takeIf { it.isNotBlank() },
                                publishedAt = published,
                                publishedLabel = date.take(80),
                                fetchedAt = fetchedAt
                            )
                        }
                        insideItem = false
                    }
                }
            }
            event = parser.next()
        }
        return articles.distinctBy { it.url }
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

    private fun readElementText(
        parser: XmlPullParser,
        onImageCandidate: (String) -> Unit = {}
    ): String {
        val result = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> {
                    if (parser.name.equals("img", ignoreCase = true)) {
                        listOf(
                            "data-src",
                            "data-lazy-src",
                            "data-original",
                            "data-srcset",
                            "srcset",
                            "src"
                        ).forEach { attribute ->
                            parser.getAttributeValue(null, attribute)
                                ?.takeIf { it.isNotBlank() }
                                ?.let(onImageCandidate)
                        }
                    }
                    depth++
                }
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> {
                    parser.text?.let { result.append(it) }
                }
            }
        }
        return result.toString()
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
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(12, TimeUnit.SECONDS)
                    .callTimeout(18, TimeUnit.SECONDS)
                    .build()
                    .also { sharedClient = it }
            }
    }
}
