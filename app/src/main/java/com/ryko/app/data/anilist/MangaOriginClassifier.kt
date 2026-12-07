package com.ryko.app.data.anilist

import android.content.Context
import com.ryko.app.data.news.AniListCacheEntity
import com.ryko.app.data.news.RykoNewsDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class MangaOriginType {
    MANGA, MANHWA, MANHUA, UNKNOWN
}

data class MangaOriginClassification(
    val type: MangaOriginType,
    val confidence: Float,
    val source: String,
    val evidence: String,
    val checkedAt: Long
) {
    val isKnown: Boolean get() = type != MangaOriginType.UNKNOWN
}

/**
 * Classifies original publishing origin, not translation language, reading
 * site, publisher, or visual style.
 *
 * Pipeline:
 * 1. AniList countryOfOrigin (already included in catalogue requests).
 * 2. MangaDex originalLanguage, only after an exact normalized title match.
 * 3. UNKNOWN when evidence is missing or contradictory.
 */
class MangaOriginClassifier(context: Context) {
    private val dao = RykoNewsDatabase.get(context.applicationContext).newsDao()
    private val memory = ConcurrentHashMap<Int, CachedClassification>()
    private val locks = ConcurrentHashMap<Int, Mutex>()

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun classify(
        media: AniMedia,
        forceRefresh: Boolean = false
    ): MangaOriginClassification = withContext(Dispatchers.IO) {
        if (!media.type.equals("MANGA", ignoreCase = true)) {
            return@withContext unknown("Not a manga catalogue entry")
        }

        locks.getOrPut(media.id) { Mutex() }.withLock {
            val now = System.currentTimeMillis()
            if (!forceRefresh) {
                memory[media.id]?.takeIf { it.expiresAt > now }?.let { return@withLock it.value }
                val cached = runCatching { dao.getAniListCache(cacheKey(media.id)) }.getOrNull()
                if (cached != null && cached.expiresAt > now) {
                    val value = decode(cached.payload)
                    memory[media.id] = CachedClassification(value, cached.expiresAt)
                    return@withLock value
                }
            } else {
                memory.remove(media.id)
                runCatching { dao.deleteAniListCache(cacheKey(media.id)) }
            }

            val country = media.countryOfOrigin.trim().uppercase()
            val directType = typeFromCountry(country)
            val result = when {
                directType != MangaOriginType.UNKNOWN -> MangaOriginClassification(
                    type = directType,
                    confidence = 1.0f,
                    source = "AniList countryOfOrigin",
                    evidence = "Country of creation: $country",
                    checkedAt = now
                )
                country.isNotBlank() -> MangaOriginClassification(
                    type = MangaOriginType.UNKNOWN,
                    confidence = 0f,
                    source = "AniList countryOfOrigin",
                    evidence = "Country '$country' is outside the supported origin categories",
                    checkedAt = now
                )
                else -> classifyWithMangaDex(media, now)
            }

            val ttl = if (result.isKnown) KNOWN_CACHE_TTL else UNKNOWN_CACHE_TTL
            val expiresAt = now + ttl
            memory[media.id] = CachedClassification(result, expiresAt)
            runCatching {
                dao.saveAniListCache(
                    AniListCacheEntity(
                        cacheKey = cacheKey(media.id),
                        payload = encode(result),
                        cachedAt = now,
                        expiresAt = expiresAt
                    )
                )
            }
            result
        }
    }

    /** Limits fallback lookups to three concurrent requests. */
    suspend fun classifyAll(
        media: List<AniMedia>,
        forceRefresh: Boolean = false
    ): Map<Int, MangaOriginClassification> = coroutineScope {
        val semaphore = Semaphore(3)
        media.asSequence()
            .filter { it.type.equals("MANGA", ignoreCase = true) }
            .distinctBy { it.id }
            .map { item ->
                async {
                    semaphore.withPermit {
                        item.id to classify(item, forceRefresh)
                    }
                }
            }
            .toList()
            .awaitAll()
            .toMap()
    }

    private fun classifyWithMangaDex(media: AniMedia, now: Long): MangaOriginClassification {
        val searchTitle = media.title.ifBlank { media.nativeTitle }.trim()
        if (searchTitle.isBlank()) return unknown("No searchable title", now)

        return runCatching {
            val encodedTitle = URLEncoder.encode(searchTitle, StandardCharsets.UTF_8.name())
            val request = Request.Builder()
                .url("$MANGADEX_SEARCH?title=$encodedTitle&limit=10")
                .header("Accept", "application/json")
                .header("User-Agent", "Ryko-Android/1.0")
                .get()
                .build()

            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use unknown("MangaDex lookup unavailable (${response.code})", now)
                }

                val root = JSONObject(response.body?.string().orEmpty())
                val rows = root.optJSONArray("data") ?: JSONArray()
                val exactMatches = (0 until rows.length()).mapNotNull { index ->
                    val row = rows.optJSONObject(index) ?: return@mapNotNull null
                    val attributes = row.optJSONObject("attributes") ?: return@mapNotNull null
                    if (!hasExactTitle(attributes, searchTitle)) return@mapNotNull null
                    attributes.optString("originalLanguage").trim().lowercase()
                        .takeIf { it.isNotBlank() }
                }

                if (exactMatches.isEmpty()) {
                    unknown("No exact title match in MangaDex", now)
                } else {
                    val mapped = exactMatches.map(::typeFromOriginalLanguage).distinct()
                    if (mapped.size == 1 && mapped.first() != MangaOriginType.UNKNOWN) {
                        MangaOriginClassification(
                            type = mapped.first(),
                            confidence = 0.95f,
                            source = "MangaDex originalLanguage",
                            evidence = "Exact title match; original language: ${exactMatches.distinct().joinToString()}",
                            checkedAt = now
                        )
                    } else {
                        unknown("MangaDex returned ambiguous or unsupported origin languages", now)
                    }
                }
            }
        }.getOrElse { failure ->
            unknown("MangaDex lookup failed: ${failure.javaClass.simpleName}", now)
        }
    }

    private fun hasExactTitle(attributes: JSONObject, query: String): Boolean {
        val expected = normalizeTitle(query)
        if (expected.isBlank()) return false

        val titleObject = attributes.optJSONObject("title")
        if (titleObject != null) {
            val keys = titleObject.keys()
            while (keys.hasNext()) {
                if (normalizeTitle(titleObject.optString(keys.next())) == expected) return true
            }
        }

        val alternatives = attributes.optJSONArray("altTitles") ?: return false
        for (index in 0 until alternatives.length()) {
            val alternative = alternatives.optJSONObject(index) ?: continue
            val keys = alternative.keys()
            while (keys.hasNext()) {
                if (normalizeTitle(alternative.optString(keys.next())) == expected) return true
            }
        }
        return false
    }

    private fun normalizeTitle(value: String): String =
        value.lowercase().filter(Char::isLetterOrDigit)

    private fun unknown(
        evidence: String,
        checkedAt: Long = System.currentTimeMillis()
    ) = MangaOriginClassification(
        type = MangaOriginType.UNKNOWN,
        confidence = 0f,
        source = "Insufficient evidence",
        evidence = evidence,
        checkedAt = checkedAt
    )

    private fun cacheKey(id: Int) = "manga-origin-v1-$id"

    private fun encode(value: MangaOriginClassification): String =
        JSONObject()
            .put("type", value.type.name)
            .put("confidence", value.confidence.toDouble())
            .put("source", value.source)
            .put("evidence", value.evidence)
            .put("checkedAt", value.checkedAt)
            .toString()

    private fun decode(payload: String): MangaOriginClassification {
        val json = JSONObject(payload)
        val type = runCatching { MangaOriginType.valueOf(json.optString("type")) }
            .getOrDefault(MangaOriginType.UNKNOWN)
        return MangaOriginClassification(
            type = type,
            confidence = json.optDouble("confidence", 0.0).toFloat(),
            source = json.optString("source", "Cached metadata"),
            evidence = json.optString("evidence"),
            checkedAt = json.optLong("checkedAt")
        )
    }

    private data class CachedClassification(
        val value: MangaOriginClassification,
        val expiresAt: Long
    )

    companion object {
        private const val MANGADEX_SEARCH = "https://api.mangadex.org/manga"
        private const val KNOWN_CACHE_TTL = 90L * 24L * 60L * 60L * 1000L
        private const val UNKNOWN_CACHE_TTL = 12L * 60L * 60L * 1000L

        internal fun typeFromCountry(country: String?): MangaOriginType =
            when (country?.trim()?.uppercase()) {
                "JP" -> MangaOriginType.MANGA
                "KR" -> MangaOriginType.MANHWA
                "CN", "TW", "HK", "MO" -> MangaOriginType.MANHUA
                else -> MangaOriginType.UNKNOWN
            }

        internal fun typeFromOriginalLanguage(language: String?): MangaOriginType {
            val normalized = language?.trim()?.lowercase().orEmpty()
            return when {
                normalized == "ja" || normalized == "jpn" -> MangaOriginType.MANGA
                normalized == "ko" || normalized == "kor" -> MangaOriginType.MANHWA
                normalized == "zh" || normalized.startsWith("zh-") ||
                    normalized == "zho" || normalized == "chi" -> MangaOriginType.MANHUA
                else -> MangaOriginType.UNKNOWN
            }
        }
    }
}
