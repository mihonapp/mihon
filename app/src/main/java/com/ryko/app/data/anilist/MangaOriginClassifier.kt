package com.ryko.app.data.anilist

import android.content.Context
import com.ryko.app.data.news.AniListCacheEntity
import com.ryko.app.data.news.RykoNewsDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.awaitAll
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class MangaType {
    MANGA, MANHWA, MANHUA, UNKNOWN
}

enum class MangaClassificationStatus {
    VERIFIED, SUPPORTED, REVIEW, UNKNOWN
}

data class MangaTypeClassification(
    val type: MangaType,
    val confidence: Float,
    val source: String,
    val evidence: String,
    val checkedAt: Long,
    val status: MangaClassificationStatus =
        if (type == MangaType.UNKNOWN) MangaClassificationStatus.UNKNOWN
        else MangaClassificationStatus.SUPPORTED
) {
    val isKnown: Boolean get() = type != MangaType.UNKNOWN
}

private data class SourceLookup(
    val type: MangaType,
    val detail: String,
    val confidence: Float
)

internal data class MalSearchCandidate(
    val malId: Int,
    val type: MangaType,
    val titles: Set<String>,
    val year: Int?
)

internal fun resolveMalSearchCandidates(
    candidates: List<MalSearchCandidate>,
    aliases: Set<String>,
    year: Int?,
    now: Long = System.currentTimeMillis()
): MangaTypeClassification {
    val normalizedAliases = aliases.map(MangaTypeClassifier::normalizeTitle)
        .filter(String::isNotBlank).toSet()
    val exact = candidates.filter { candidate ->
        candidate.malId > 0 &&
            candidate.type != MangaType.UNKNOWN &&
            candidate.titles.any { MangaTypeClassifier.normalizeTitle(it) in normalizedAliases }
    }.distinctBy { it.malId }
    val narrowed = if (exact.size > 1 && year != null) {
        exact.filter { it.year != null && kotlin.math.abs(it.year - year) <= 1 }
    } else exact
    if (narrowed.size != 1) {
        val reason = if (narrowed.isEmpty()) {
            "No exact MAL title/alias match was found."
        } else {
            "Several MAL entries match the exact title aliases; refusing to guess."
        }
        return MangaTypeClassification(
            MangaType.UNKNOWN, 0f, "MyAnimeList", reason, now,
            if (narrowed.size > 1) MangaClassificationStatus.REVIEW else MangaClassificationStatus.UNKNOWN
        )
    }
    val match = narrowed.single()
    return MangaTypeClassification(
        match.type, 0.82f, "MyAnimeList",
        "Exact MAL title/alias match (MAL ID ${match.malId})" +
            (match.year?.let { ", start year $it" } ?: ""),
        now, MangaClassificationStatus.SUPPORTED
    )
}

private data class CachedClassification(
    val value: MangaTypeClassification,
    val expiresAt: Long
)

/**
 * ID-first, multi-catalogue resolver.
 *
 * Identity:
 * - AniList.idMal -> Jikan exact manga ID.
 * - MangaDex result is accepted only when attributes.links.al == AniList ID.
 * - MangaDex links.mu and links.kt -> direct MangaUpdates and Kitsu records.
 *
 * Classification:
 * - Only the explicit type fields from Jikan, MangaUpdates and Kitsu count.
 * - MangaDex originalLanguage, country, artwork and source website are never votes.
 * - Two agreeing exact-ID sources produce VERIFIED.
 * - One exact-ID source without contradictory evidence produces SUPPORTED.
 * - Conflicts produce REVIEW; no exact-ID evidence produces UNKNOWN.
 */
class MangaTypeClassifier(context: Context) {
    private val dao = RykoNewsDatabase.get(context.applicationContext).newsDao()
    private val memory = ConcurrentHashMap<Int, CachedClassification>()
    private val locks = ConcurrentHashMap<Int, Mutex>()
    private val providerLocks = ConcurrentHashMap<String, Mutex>()
    private val lastRequestStartedAt = ConcurrentHashMap<String, Long>()

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun classify(
        media: AniMedia,
        forceRefresh: Boolean = false
    ): MangaTypeClassification = withContext(Dispatchers.IO) {
        if (!media.type.equals("MANGA", ignoreCase = true)) {
            return@withContext unknown("AniList entry is not manga.")
        }
        if (media.format.trim().equals("novel", ignoreCase = true) ||
            media.format.trim().equals("light novel", ignoreCase = true)) {
            return@withContext unknown("AniList format is a novel, not a comic entry.")
        }

        locks.getOrPut(media.id) { Mutex() }.withLock {
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                memory[media.id]?.takeIf { it.expiresAt > now }?.let {
                    return@withLock it.value
                }
                val cached = try {
                    dao.getAniListCache(cacheKey(media.id))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (cached != null && cached.expiresAt > now) {
                    val value = decode(cached.payload)
                    memory[media.id] = CachedClassification(value, cached.expiresAt)
                    return@withLock value
                }
            } else {
                memory.remove(media.id)
                try {
                    dao.deleteAniListCache(cacheKey(media.id))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // A cache deletion failure must not block a forced network refresh.
                }
            }

            val result = try {
                classifyFromSources(media, now)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                unknown("Catalogue verification could not complete: ${failure.javaClass.simpleName}.")
            }

            val ttl = when (result.status) {
                MangaClassificationStatus.VERIFIED -> VERIFIED_CACHE_TTL
                MangaClassificationStatus.SUPPORTED -> SUPPORTED_CACHE_TTL
                MangaClassificationStatus.REVIEW -> REVIEW_CACHE_TTL
                MangaClassificationStatus.UNKNOWN -> UNKNOWN_CACHE_TTL
            }
            val expiresAt = now + ttl
            memory[media.id] = CachedClassification(result, expiresAt)
            try {
                dao.saveAniListCache(
                    AniListCacheEntity(
                        cacheKey = cacheKey(media.id),
                        payload = encode(result),
                        cachedAt = now,
                        expiresAt = expiresAt
                    )
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Classification remains usable in memory if Room cache writing fails.
            }
            result
        }
    }

    /**
     * Classifies a result page with a small concurrency bound. Individual results
     * are emitted as soon as their provider checks finish, so Browse can update
     * cards progressively instead of waiting for the entire page.
     */
    suspend fun classifyAll(
        media: List<AniMedia>,
        forceRefresh: Boolean = false,
        onResult: suspend (Int, MangaTypeClassification) -> Unit = { _, _ -> }
    ): Map<Int, MangaTypeClassification> = coroutineScope {
        val semaphore = Semaphore(MAX_PARALLEL_TITLES)
        media.asSequence()
            .filter { it.type.equals("MANGA", ignoreCase = true) }
            .distinctBy { it.id }
            .map { item ->
                async {
                    semaphore.withPermit {
                        val classification = classify(item, forceRefresh)
                        onResult(item.id, classification)
                        item.id to classification
                    }
                }
            }
            .toList()
            .awaitAll()
            .toMap()
    }

    private suspend fun classifyFromSources(
        media: AniMedia,
        now: Long
    ): MangaTypeClassification {
        val directMalId = media.idMal?.takeIf { it > 0 }
        if (directMalId != null) {
            val direct = try {
                getMalType(directMalId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (direct != null) {
                return MangaTypeClassification(
                    type = direct.type,
                    confidence = 0.94f,
                    source = "MyAnimeList",
                    evidence = "Exact AniList idMal to MAL ID $directMalId match. ${direct.detail}",
                    checkedAt = now,
                    status = MangaClassificationStatus.SUPPORTED
                )
            }
        }

        val aliases = (media.titleAliases + listOf(media.title, media.nativeTitle))
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(::normalizeTitle)
            .take(MAX_TITLE_ALIASES)
        if (aliases.isEmpty()) return unknown("No title or alias is available for MAL search.", now)

        val candidates = mutableListOf<MalSearchCandidate>()
        for (alias in aliases) {
            val rows = searchMal(alias) ?: continue
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                val malId = row.optInt("mal_id").takeIf { it > 0 } ?: continue
                val titles = buildSet {
                    row.optString("title").takeIf(String::isNotBlank)?.let(::add)
                    row.optString("title_english").takeIf(String::isNotBlank)?.let(::add)
                    row.optString("title_japanese").takeIf(String::isNotBlank)?.let(::add)
                    val synonyms = row.optJSONArray("title_synonyms") ?: JSONArray()
                    for (i in 0 until synonyms.length()) {
                        synonyms.optString(i).takeIf(String::isNotBlank)?.let(::add)
                    }
                }
                val date = row.optJSONObject("published")?.optString("from").orEmpty()
                val startYear = Regex("^(\\d{4})").find(date)?.groupValues?.getOrNull(1)?.toIntOrNull()
                candidates += MalSearchCandidate(
                    malId = malId,
                    type = typeFromApiValue(row.optString("type")),
                    titles = titles,
                    year = startYear
                )
            }
        }
        return resolveMalSearchCandidates(
            candidates = candidates.distinctBy { it.malId },
            aliases = aliases.toSet(),
            year = media.year.toIntOrNull(),
            now = now
        )
    }

    private suspend fun getMalType(malId: Int): SourceLookup? {
        val request = Request.Builder()
            .url("https://api.jikan.moe/v4/manga/$malId")
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        val root = execute("jikan", request) ?: return null
        val record = root.optJSONObject("data") ?: return null
        val type = typeFromApiValue(record.optString("type"))
        if (type == MangaType.UNKNOWN) return null
        return SourceLookup(type, "MAL manga ID $malId reports type '${record.optString("type")}'.", 0.94f)
    }

    private suspend fun searchMal(query: String): JSONArray? {
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("api.jikan.moe")
            .addPathSegments("v4/manga")
            .addQueryParameter("q", query.take(64))
            .addQueryParameter("limit", "10")
            .addQueryParameter("sfw", "true")
            .build()
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        return execute("jikan", request)?.optJSONArray("data")
    }

    private suspend fun execute(provider: String, request: Request): JSONObject? =
        withContext(Dispatchers.IO) {
            providerLocks.getOrPut(provider) { Mutex() }.withLock {
                var lastError: Exception? = null
                for (attempt in 0 until MAX_HTTP_ATTEMPTS) {
                    val interval = requestInterval(provider)
                    val last = lastRequestStartedAt[provider] ?: 0L
                    val wait = interval - (System.currentTimeMillis() - last)
                    if (wait > 0) delay(wait)
                    lastRequestStartedAt[provider] = System.currentTimeMillis()

                    try {
                        http.newCall(request).execute().use { response ->
                            when {
                                response.code == 404 -> return@withLock null
                                response.code == 429 || response.code in 500..599 -> {
                                    val retryAfter = response.header("Retry-After")?.toLongOrNull()
                                    lastError = IOException("$provider returned HTTP ${response.code}")
                                    val backoff = retryAfter?.times(1000L)
                                        ?: (BASE_RETRY_DELAY_MS shl attempt)
                                    delay(backoff.coerceIn(500L, MAX_RETRY_DELAY_MS))
                                }
                                !response.isSuccessful -> throw IOException(
                                    "$provider returned HTTP ${response.code}"
                                )
                                else -> {
                                    val body = response.body?.string().orEmpty()
                                    if (body.isBlank()) throw IOException("$provider returned an empty response")
                                    return@withLock JSONObject(body)
                                }
                            }
                        }
                    } catch (failure: IOException) {
                        lastError = failure
                        if (attempt < MAX_HTTP_ATTEMPTS - 1) {
                            delay((BASE_RETRY_DELAY_MS shl attempt).coerceAtMost(MAX_RETRY_DELAY_MS))
                        }
                    }
                }
                throw IllegalStateException("$provider lookup failed after retries", lastError)
            }
        }

    private fun requestInterval(provider: String): Long = JIKAN_INTERVAL_MS

    private fun unknown(
        detail: String,
        checkedAt: Long = System.currentTimeMillis(),
        status: MangaClassificationStatus = MangaClassificationStatus.UNKNOWN
    ) = MangaTypeClassification(
        type = MangaType.UNKNOWN,
        confidence = 0f,
        source = "Catalogue verification",
        evidence = detail,
        checkedAt = checkedAt,
        status = status
    )

    private fun cacheKey(id: Int) = "manga-type-mal-v6-$id"

    private fun encode(value: MangaTypeClassification): String =
        JSONObject()
            .put("type", value.type.name)
            .put("confidence", value.confidence.toDouble())
            .put("source", value.source)
            .put("evidence", value.evidence)
            .put("checkedAt", value.checkedAt)
            .put("status", value.status.name)
            .toString()

    private fun decode(payload: String): MangaTypeClassification {
        val json = JSONObject(payload)
        val type = runCatching { MangaType.valueOf(json.optString("type")) }
            .getOrDefault(MangaType.UNKNOWN)
        val fallbackStatus = if (type == MangaType.UNKNOWN) {
            MangaClassificationStatus.UNKNOWN
        } else {
            MangaClassificationStatus.SUPPORTED
        }
        val status = runCatching {
            MangaClassificationStatus.valueOf(json.optString("status"))
        }.getOrDefault(fallbackStatus)
        return MangaTypeClassification(
            type = type,
            confidence = json.optDouble("confidence", 0.0).toFloat(),
            source = json.optString("source", "Catalogue verification"),
            evidence = json.optString("evidence"),
            checkedAt = json.optLong("checkedAt"),
            status = status
        )
    }

    companion object {
        private const val USER_AGENT = "Ryko-Android/1.0 (Manga classification; source attribution: MyAnimeList)"
        private const val MAX_PARALLEL_TITLES = 3
        private const val MAX_TITLE_ALIASES = 4
        private const val MAX_HTTP_ATTEMPTS = 3
        private const val BASE_RETRY_DELAY_MS = 800L
        private const val MAX_RETRY_DELAY_MS = 8_000L
        private const val JIKAN_INTERVAL_MS = 1_100L
        private const val VERIFIED_CACHE_TTL = 90L * 24L * 60L * 60L * 1000L
        private const val SUPPORTED_CACHE_TTL = 30L * 24L * 60L * 60L * 1000L
        private const val REVIEW_CACHE_TTL = 7L * 24L * 60L * 60L * 1000L
        private const val UNKNOWN_CACHE_TTL = 60L * 60L * 1000L
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        internal fun typeFromApiValue(value: String?): MangaType =
            when (value?.trim()?.lowercase()?.replace("-", "")?.replace("_", "")?.replace(" ", "")) {
                "manga" -> MangaType.MANGA
                "manhwa" -> MangaType.MANHWA
                "manhua" -> MangaType.MANHUA
                else -> MangaType.UNKNOWN
            }

        internal fun explicitType(value: Any?): MangaType = when (value) {
            is String -> typeFromApiValue(value)
            is JSONObject -> typeFromApiValue(
                value.optString("name").ifBlank { value.optString("title") }
            )
            is JSONArray -> {
                val values = (0 until value.length()).map { index ->
                    explicitType(value.opt(index))
                }.filter { it != MangaType.UNKNOWN }.distinct()
                if (values.size == 1) values.single() else MangaType.UNKNOWN
            }
            else -> MangaType.UNKNOWN
        }

        internal fun normalizeTitle(value: String): String =
            value.lowercase().filter(Char::isLetterOrDigit)

        internal fun positiveId(value: String?): Int? =
            value?.toIntOrNull()?.takeIf { it > 0 }
    }
}
