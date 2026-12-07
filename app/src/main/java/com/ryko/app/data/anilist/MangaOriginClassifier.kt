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
 * Uses independent catalogue records rather than AniList country-of-origin.
 * MAL is matched through AniList's exact MAL ID; MangaUpdates requires an exact
 * normalized title and compatible year; MangaDex must link back to this AniList ID.
 * MangaDex original language is only a low-weight corroborating signal. A label
 * is emitted only when both explicit type catalogues agree; otherwise UNKNOWN.
 *
 * External metadata is cached, requests are serialized, and catalogue attribution
 * is included in the evidence shown to users.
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
                classifyFromSources(media, now)
            } catch (failure: Exception) {
                unknown("Catalogue lookup failed: ${failure.javaClass.simpleName}", now)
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

    /**
     * Consensus from independently maintained catalogue records.
     * MAL is queried only through AniList's exact idMal cross-reference.
     * MangaDex is accepted only when links.al equals this AniList ID; its
     * originalLanguage is a low-weight corroborating signal, never decisive.
     * MangaUpdates requires an exact normalized title and compatible year.
     */
    private suspend fun classifyFromSources(
        media: AniMedia,
        now: Long
    ): MangaTypeClassification {
        val votes = linkedMapOf<String, MangaType>()

        media.idMal?.takeIf { it > 0 }?.let { malId ->
            runCatching { getMalType(malId) }.getOrNull()
                ?.let { type -> if (type != MangaType.UNKNOWN) {
                    votes["MyAnimeList"] = type
                } }
        }

        runCatching { getMangaDexType(media) }.getOrNull()
            ?.let { type -> if (type != MangaType.UNKNOWN) {
                votes["MangaDex (linked record; language corroboration)"] = type
            } }

        runCatching { getMangaUpdatesType(media) }.getOrNull()
            ?.let { type -> if (type != MangaType.UNKNOWN) {
                votes["MangaUpdates"] = type
            } }

        val explicitVotes = votes.keys.count { it == "MyAnimeList" || it == "MangaUpdates" }
        if (explicitVotes < 2) {
            return unknown(
                "Needs two agreeing explicit catalogue type records; found " +
                    "${votes.keys.filter { it != "MangaDex (linked record; language corroboration)" }.joinToString().ifBlank { "none" }}",
                now
            )
        }

        val scores = mutableMapOf<MangaType, Int>()
        votes.forEach { (source, type) ->
            val weight = when {
                source == "MyAnimeList" -> 2
                source == "MangaUpdates" -> 2
                else -> 1
            }
            scores[type] = (scores[type] ?: 0) + weight
        }
        val ranked = scores.entries.sortedByDescending { it.value }
        val winner = ranked.firstOrNull() ?: return unknown("No usable catalogue votes", now)
        val runnerUp = ranked.getOrNull(1)?.value ?: 0
        val margin = winner.value - runnerUp
        if (margin < MIN_SCORE_MARGIN) {
            return unknown(
                "Catalogue sources disagree or confidence margin is too small: " +
                    votes.entries.joinToString { "${it.key}=${it.value.name}" },
                now
            )
        }

        val sourceNames = votes.keys.joinToString()
        return known(
            winner.key,
            "Consensus from $sourceNames; weighted score ${winner.value}, margin $margin",
            (0.70f + (margin.coerceAtMost(4) * 0.06f)).coerceAtMost(0.94f),
            now
        )
    }

    private suspend fun getMalType(malId: Int): MangaType {
        val request = Request.Builder()
            .url("https://api.jikan.moe/v4/manga/$malId")
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        val root = execute(request)
        return typeFromApiValue(root.optJSONObject("data")?.optString("type"))
    }

    private suspend fun getMangaDexType(media: AniMedia): MangaType {
        val titles = listOf(media.title, media.nativeTitle)
            .map(String::trim).filter(String::isNotBlank).distinctBy(::normalizeTitle)
        for (title in titles) {
            val url = okhttp3.HttpUrl.Builder()
                .scheme("https").host("api.mangadex.org").addPathSegment("manga")
                .addQueryParameter("title", title)
                .addQueryParameter("limit", "10")
                .build()
            val request = Request.Builder().url(url).get()
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT).build()
            val root = execute(request)
            val rows = root.optJSONArray("data") ?: continue
            for (index in 0 until rows.length()) {
                val attrs = rows.optJSONObject(index)?.optJSONObject("attributes") ?: continue
                val links = attrs.optJSONObject("links") ?: continue
                if (links.optString("al") != media.id.toString()) continue
                return typeFromMangaDexLanguage(attrs.optString("originalLanguage"))
            }
        }
        return MangaType.UNKNOWN
    }

    private suspend fun getMangaUpdatesType(media: AniMedia): MangaType {
        val aliases = listOf(media.title, media.nativeTitle)
            .map(::normalizeTitle).filter(String::isNotBlank).toSet()
        if (aliases.isEmpty()) return MangaType.UNKNOWN
        val queries = listOf(media.title, media.nativeTitle)
            .map(String::trim).filter(String::isNotBlank).distinctBy(::normalizeTitle)
        val year = media.year.toIntOrNull()

        for (query in queries) {
            val root = postSearch(query)
            val rows = root.optJSONArray("results") ?: root.optJSONArray("data") ?: JSONArray()
            val matches = (0 until rows.length()).mapNotNull { index ->
                val outer = rows.optJSONObject(index) ?: return@mapNotNull null
                val record = outer.optJSONObject("record") ?: outer
                val candidateTitle = record.optString("title").trim()
                if (normalizeTitle(candidateTitle) !in aliases) return@mapNotNull null
                val candidateYear = record.optString("year").toIntOrNull()
                if (year != null && candidateYear != null && kotlin.math.abs(year - candidateYear) > 1) {
                    return@mapNotNull null
                }
                val id = record.optInt("series_id").takeIf { it > 0 }
                    ?: record.optInt("id").takeIf { it > 0 }
                    ?: return@mapNotNull null
                val type = readType(record).takeIf { it != MangaType.UNKNOWN } ?: readType(outer)
                Candidate(id, candidateTitle, type)
            }.distinctBy { it.id }

            val types = matches.map { it.type }.filter { it != MangaType.UNKNOWN }.distinct()
            if (types.size > 1) return MangaType.UNKNOWN
            if (types.size == 1) return types.single()
            if (matches.size == 1) {
                val detail = getSeries(matches.single().id)
                val record = detail.optJSONObject("record") ?: detail
                val type = readType(record).takeIf { it != MangaType.UNKNOWN } ?: readType(detail)
                if (type != MangaType.UNKNOWN) return type
            }
        }
        return MangaType.UNKNOWN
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
                if (response.code == 429) throw IllegalStateException("Catalogue rate limit reached")
                if (!response.isSuccessful) throw IllegalStateException("Catalogue returned HTTP ${response.code}")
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
        source = "Catalogue consensus",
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

    private fun cacheKey(id: Int) = "manga-type-v3-$id"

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
        private const val USER_AGENT = "Ryko-Android/1.0 (Manga type metadata; source attribution: MangaUpdates and MangaDex)"
        private const val MIN_REQUEST_INTERVAL_MS = 1100L
        private const val MIN_SCORE_MARGIN = 2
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

        internal fun typeFromMangaDexLanguage(value: String?): MangaType =
            when (value?.trim()?.lowercase()) {
                "ja" -> MangaType.MANGA
                "ko" -> MangaType.MANHWA
                "zh", "zh-hk", "zh-tw" -> MangaType.MANHUA
                else -> MangaType.UNKNOWN
            }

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
