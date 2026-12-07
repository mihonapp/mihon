package com.ryko.app.data.anilist

import android.content.Context
import com.ryko.app.data.news.AniListCacheEntity
import com.ryko.app.data.news.RykoNewsDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class MangaType {
    MANGA, MANHWA, MANHUA, UNKNOWN
}

data class MangaTypeClassification(
    val type: MangaType,
    val confidence: Float,
    val source: String,
    val evidence: String,
    val checkedAt: Long
) {
    val isKnown: Boolean get() = type != MangaType.UNKNOWN
}

/**
 * Uses MangaUpdates' explicit series-type metadata. It does not infer type from
 * country, language, names, artwork, genre, or the site hosting a translation.
 *
 * MangaUpdates requests attribution, reasonable request spacing, and caching.
 * Search results are accepted only after an exact normalized title match.
 */
class MangaTypeClassifier(context: Context) {
    private val dao = RykoNewsDatabase.get(context.applicationContext).newsDao()
    private val memory = ConcurrentHashMap<Int, CachedClassification>()
    private val locks = ConcurrentHashMap<Int, Mutex>()
    private val requestMutex = Mutex()
    @Volatile private var lastRequestStartedAt = 0L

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
            return@withContext unknown("AniList entry is not manga")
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

            val result = try {
                classifyFromMangaUpdates(media, now)
            } catch (failure: Exception) {
                unknown("MangaUpdates lookup failed: ${failure.javaClass.simpleName}", now)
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

    /**
     * Deliberately sequential: MangaUpdates asks API consumers to space requests.
     * Existing cache entries return immediately, so repeat browsing is fast.
     */
    suspend fun classifyAll(
        media: List<AniMedia>,
        forceRefresh: Boolean = false
    ): Map<Int, MangaTypeClassification> {
        val results = linkedMapOf<Int, MangaTypeClassification>()
        media.asSequence()
            .filter { it.type.equals("MANGA", ignoreCase = true) }
            .distinctBy { it.id }
            .forEach { item -> results[item.id] = classify(item, forceRefresh) }
        return results
    }

    private suspend fun classifyFromMangaUpdates(
        media: AniMedia,
        now: Long
    ): MangaTypeClassification {
        val aliases = listOf(media.title, media.nativeTitle)
            .map(::normalizeTitle)
            .filter { it.isNotBlank() }
            .distinct()
        if (aliases.isEmpty()) return unknown("No title available for an exact catalogue match", now)

        val queries = listOf(media.title, media.nativeTitle)
            .map(String::trim)
            .filter { it.isNotBlank() }
            .distinctBy(::normalizeTitle)

        for (query in queries) {
            val root = postSearch(query)
            val rows = root.optJSONArray("results") ?: root.optJSONArray("data") ?: JSONArray()
            val exact = (0 until rows.length()).mapNotNull { index ->
                val outer = rows.optJSONObject(index) ?: return@mapNotNull null
                val record = outer.optJSONObject("record") ?: outer
                val candidateTitle = record.optString("title").trim()
                if (normalizeTitle(candidateTitle) !in aliases) return@mapNotNull null
                val id = record.optInt("series_id").takeIf { it > 0 }
                    ?: record.optInt("id").takeIf { it > 0 }
                    ?: return@mapNotNull null
                val candidateType = readType(record).takeIf { it != MangaType.UNKNOWN }
                    ?: readType(outer)
                Candidate(id, candidateTitle, candidateType)
            }.distinctBy { it.id }

            if (exact.isEmpty()) continue

            val knownTypes = exact.map { it.type }.filter { it != MangaType.UNKNOWN }.distinct()
            if (knownTypes.size > 1) {
                return unknown("MangaUpdates returned conflicting types for exact-title matches", now)
            }
            if (knownTypes.size == 1) {
                val chosen = exact.first { it.type == knownTypes.single() }
                return known(
                    chosen.type,
                    "Exact title match in MangaUpdates series catalogue (series ${chosen.id})",
                    0.97f,
                    now
                )
            }

            if (exact.size == 1) {
                val detail = getSeries(exact.single().id)
                val detailRecord = detail.optJSONObject("record") ?: detail
                val detailType = readType(detailRecord).takeIf { it != MangaType.UNKNOWN }
                    ?: readType(detail)
                if (detailType != MangaType.UNKNOWN) {
                    return known(
                        detailType,
                        "Exact title match; type read from MangaUpdates series ${exact.single().id}",
                        0.98f,
                        now
                    )
                }
            }
            return unknown("MangaUpdates title match did not contain an unambiguous series type", now)
        }

        return unknown("No exact title match found in MangaUpdates", now)
    }

    private suspend fun postSearch(title: String): JSONObject {
        val payload = JSONObject()
            .put("search", title)
            .put("stype", "title")
            .put("page", 1)
            .put("perpage", 10)
        val request = Request.Builder()
            .url("$BASE_URL/series/search")
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        return execute(request)
    }

    private suspend fun getSeries(seriesId: Int): JSONObject {
        val request = Request.Builder()
            .url("$BASE_URL/series/$seriesId")
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        return execute(request)
    }

    private suspend fun execute(request: Request): JSONObject = withContext(Dispatchers.IO) {
        requestMutex.withLock {
            val elapsed = System.currentTimeMillis() - lastRequestStartedAt
            val wait = MIN_REQUEST_INTERVAL_MS - elapsed
            if (wait > 0) delay(wait)
            lastRequestStartedAt = System.currentTimeMillis()
            http.newCall(request).execute().use { response ->
                if (response.code == 429) throw IllegalStateException("MangaUpdates rate limit reached")
                if (!response.isSuccessful) throw IllegalStateException("MangaUpdates returned HTTP ${response.code}")
                JSONObject(response.body?.string().orEmpty())
            }
        }
    }

    private fun known(
        type: MangaType,
        evidence: String,
        confidence: Float,
        checkedAt: Long
    ) = MangaTypeClassification(
        type = type,
        confidence = confidence,
        source = "MangaUpdates",
        evidence = evidence,
        checkedAt = checkedAt
    )

    private fun unknown(evidence: String, checkedAt: Long = System.currentTimeMillis()) =
        MangaTypeClassification(
            type = MangaType.UNKNOWN,
            confidence = 0f,
            source = "MangaUpdates",
            evidence = evidence,
            checkedAt = checkedAt
        )

    private fun cacheKey(id: Int) = "manga-type-v2-$id"

    private fun encode(value: MangaTypeClassification): String =
        JSONObject()
            .put("type", value.type.name)
            .put("confidence", value.confidence.toDouble())
            .put("source", value.source)
            .put("evidence", value.evidence)
            .put("checkedAt", value.checkedAt)
            .toString()

    private fun decode(payload: String): MangaTypeClassification {
        val json = JSONObject(payload)
        val type = runCatching { MangaType.valueOf(json.optString("type")) }
            .getOrDefault(MangaType.UNKNOWN)
        return MangaTypeClassification(
            type = type,
            confidence = json.optDouble("confidence", 0.0).toFloat(),
            source = json.optString("source", "MangaUpdates"),
            evidence = json.optString("evidence"),
            checkedAt = json.optLong("checkedAt")
        )
    }

    private data class CachedClassification(
        val value: MangaTypeClassification,
        val expiresAt: Long
    )

    private data class Candidate(
        val id: Int,
        val title: String,
        val type: MangaType
    )

    companion object {
        private const val BASE_URL = "https://api.mangaupdates.com/v1"
        private const val USER_AGENT = "Ryko-Android/1.0 (Manga type metadata; MangaUpdates attribution)"
        private const val MIN_REQUEST_INTERVAL_MS = 750L
        private const val KNOWN_CACHE_TTL = 90L * 24L * 60L * 60L * 1000L
        private const val UNKNOWN_CACHE_TTL = 12L * 60L * 60L * 1000L
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        internal fun typeFromApiValue(value: String?): MangaType =
            when (value?.trim()?.lowercase()) {
                "manga" -> MangaType.MANGA
                "manhwa" -> MangaType.MANHWA
                "manhua" -> MangaType.MANHUA
                else -> MangaType.UNKNOWN
            }

        internal fun normalizeTitle(value: String): String =
            value.lowercase().filter(Char::isLetterOrDigit)

        private fun readType(json: JSONObject): MangaType {
            val raw = json.opt("type")
            val value = when (raw) {
                is String -> raw
                is JSONObject -> raw.optString("name").ifBlank { raw.optString("title") }
                else -> ""
            }
            return typeFromApiValue(value)
        }
    }
}
