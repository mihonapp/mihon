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
import java.util.concurrent.ConcurrentLinkedQueue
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

/** One explicit type field returned by a catalogue. */
internal data class CatalogueTypeEvidence(
    val source: String,
    val type: MangaType,
    val exactIdentity: Boolean,
    val detail: String
)

/**
 * Resolve only explicit catalogue type fields.
 *
 * MangaDex is an identity bridge only: a MangaDex record is accepted when its
 * links.al exactly equals the AniList ID. Its language and country fields are
 * deliberately never converted into a type.
 */
internal fun resolveCatalogueEvidence(
    evidence: List<CatalogueTypeEvidence>,
    identityConflict: Boolean = false,
    now: Long = System.currentTimeMillis()
): MangaTypeClassification {
    // Non-exact title/year candidates are discovery hints only. They must never
    // create a conflict or influence the selected type.
    val usable = evidence.filter { it.type != MangaType.UNKNOWN }
    val exact = usable.filter { it.exactIdentity }
    val sourceText = exact.joinToString { it.source }

    if (identityConflict) {
        return MangaTypeClassification(
            MangaType.UNKNOWN, 0f, sourceText.ifBlank { "Catalogue identity check" },
            "External catalogue IDs conflict for this AniList entry; manual review is required.",
            now, MangaClassificationStatus.REVIEW
        )
    }

    val distinctTypes = exact.map { it.type }.distinct()
    if (distinctTypes.size > 1) {
        return MangaTypeClassification(
            MangaType.UNKNOWN, 0f, sourceText,
            "Trusted exact-entry sources disagree: " +
                exact.joinToString { "${it.source}=${it.type.name}" },
            now, MangaClassificationStatus.REVIEW
        )
    }

    val selected = exact.firstOrNull()
    if (selected == null) {
        val reason = if (usable.isEmpty()) {
            "No linked catalogue supplied an explicit manga type."
        } else {
            "A title/year candidate was found, but no exact external-ID match confirmed its identity."
        }
        return MangaTypeClassification(
            MangaType.UNKNOWN, 0f, sourceText.ifBlank { "Catalogue lookup" },
            reason + usable.joinToString(prefix = if (usable.isEmpty()) "" else " Evidence: ") {
                "${it.source}: ${it.detail}"
            },
            now, MangaClassificationStatus.UNKNOWN
        )
    }

    val matchingExact = exact.filter { it.type == selected.type }
    val providerEvidence = matchingExact.filter { it.source.startsWith("Provider:") }
    val catalogueEvidence = matchingExact.filterNot { it.source.startsWith("Provider:") }
    val status = when {
        catalogueEvidence.size >= 2 -> MangaClassificationStatus.VERIFIED
        catalogueEvidence.size == 1 -> MangaClassificationStatus.SUPPORTED
        providerEvidence.isNotEmpty() -> MangaClassificationStatus.SUPPORTED
        else -> MangaClassificationStatus.UNKNOWN
    }
    val detail = matchingExact.joinToString { "${it.source}: ${it.detail}" }
    val statusText = when {
        status == MangaClassificationStatus.VERIFIED ->
            "Two or more exact-ID catalogue records agree."
        catalogueEvidence.isNotEmpty() ->
            "One exact-ID catalogue record supports this type; independent confirmation is not yet available."
        else ->
            "An exact entry link matched a provider with a documented exclusive catalogue scope."
    }
    return MangaTypeClassification(
        type = selected.type,
        confidence = when (status) {
            MangaClassificationStatus.VERIFIED -> 0.96f
            else -> 0.82f
        },
        source = matchingExact.joinToString { it.source },
        evidence = "$statusText $detail",
        checkedAt = now,
        status = status
    )
}

private data class MangaDexLinks(
    val malId: Int?,
    val mangaUpdatesId: Int?,
    val kitsuReference: String?
) {
    fun signature(): String = listOf(malId, mangaUpdatesId, kitsuReference)
        .joinToString("|") { it?.toString().orEmpty() }
}

private data class MangaDexResolution(
    val links: MangaDexLinks?,
    val ambiguous: Boolean,
    val detail: String
)

private data class AniListLinkedCatalogueIds(
    val malId: Int? = null,
    val mangaUpdatesId: Int? = null,
    val kitsuReference: String? = null,
    val conflictingIds: Boolean = false
)

internal fun extractAniListLinkedCatalogueIds(links: List<AniExternalLink>): AniListLinkedCatalogueIds {
    val malIds = mutableSetOf<Int>()
    val muIds = mutableSetOf<Int>()
    val kitsuRefs = mutableSetOf<String>()
    links.forEach { link ->
        val uri = runCatching { java.net.URI(link.url.trim()) }.getOrNull() ?: return@forEach
        if (!uri.scheme.equals("https", true)) return@forEach
        val host = uri.host?.lowercase() ?: return@forEach
        val path = uri.path.orEmpty()
        when (host) {
            "myanimelist.net" -> Regex("^/manga/(\\d+)(?:/.*)?$").matchEntire(path)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()?.let(malIds::add)
            "www.mangaupdates.com", "mangaupdates.com" -> Regex("^/series/(\\d+)(?:/.*)?$").matchEntire(path)
                ?.groupValues?.getOrNull(1)?.toIntOrNull()?.let(muIds::add)
            "kitsu.io", "www.kitsu.io" -> Regex("^/manga/([^/]+)(?:/.*)?$").matchEntire(path)
                ?.groupValues?.getOrNull(1)?.let { if (it.isNotBlank()) kitsuRefs.add(it) }
        }
    }
    val conflicting = malIds.size > 1 || muIds.size > 1 || kitsuRefs.size > 1
    return AniListLinkedCatalogueIds(
        malId = malIds.singleOrNull(),
        mangaUpdatesId = muIds.singleOrNull(),
        kitsuReference = kitsuRefs.singleOrNull(),
        conflictingIds = conflicting
    )
}

private data class SourceLookup(
    val type: MangaType,
    val exactIdentity: Boolean,
    val detail: String
)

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
        val errors = ConcurrentLinkedQueue<String>()
        val mangaDex = try {
            resolveMangaDexLinks(media)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errors.add("MangaDex identity lookup unavailable (${failure.javaClass.simpleName})")
            MangaDexResolution(null, false, "MangaDex identity lookup unavailable.")
        }

        val linked = mangaDex.links
        val aniListIds = extractAniListLinkedCatalogueIds(media.externalLinks)
        val providerEvidence = ExclusiveProviderRegistry.classify(media.externalLinks)
            .map { provider ->
                CatalogueTypeEvidence(
                    source = "Provider: ${provider.providerName}",
                    type = provider.type,
                    exactIdentity = true,
                    detail = "exact official entry URL ${provider.entryUrl}; ${provider.scopeNote}"
                )
            }
        val malCandidates = listOfNotNull(media.idMal, aniListIds.malId, linked?.malId).distinct()
        val muCandidates = listOfNotNull(aniListIds.mangaUpdatesId, linked?.mangaUpdatesId).distinct()
        val kitsuCandidates = listOfNotNull(aniListIds.kitsuReference, linked?.kitsuReference).distinct()
        val hasLinkedIdConflict = aniListIds.conflictingIds ||
            malCandidates.size > 1 || muCandidates.size > 1 || kitsuCandidates.size > 1
        val malId = malCandidates.singleOrNull()
        val mangaUpdatesId = muCandidates.singleOrNull()
        val kitsuReference = kitsuCandidates.singleOrNull()

        if (hasLinkedIdConflict) {
            errors.add("AniList external links and MangaDex expose conflicting catalogue IDs")
        }

        val attempts = coroutineScope {
            listOf(
                async {
                    if (malId == null || hasLinkedIdConflict) null
                    else collectLookup("MyAnimeList", true, errors) { getMalType(malId) }
                },
                async {
                    if (mangaUpdatesId != null) {
                        collectLookup("MangaUpdates", true, errors) {
                            getMangaUpdatesType(mangaUpdatesId)
                        }
                    } else {
                        collectLookup("MangaUpdates", false, errors) {
                            searchMangaUpdatesByExactTitleAndYear(media)
                        }
                    }
                },
                async {
                    val kitsuRef = kitsuReference
                    if (kitsuRef.isNullOrBlank()) null
                    else collectLookup("Kitsu", true, errors) { getKitsuType(kitsuRef) }
                }
            ).awaitAll()
        }.filterNotNull()

        val identityConflict = hasLinkedIdConflict || mangaDex.ambiguous
        val resolved = resolveCatalogueEvidence(
            evidence = providerEvidence + attempts.map {
                CatalogueTypeEvidence(it.first, it.second.type, it.second.exactIdentity, it.second.detail)
            },
            identityConflict = identityConflict,
            now = now
        )

        if (mangaDex.ambiguous) {
            return resolved.copy(
                evidence = "MangaDex found multiple incompatible AniList-linked records. " + resolved.evidence
            )
        }

        val extra = buildList {
            if (mangaDex.detail.isNotBlank()) add(mangaDex.detail)
            if (errors.isNotEmpty()) add(errors.joinToString())
        }
        return if (extra.isEmpty()) resolved else resolved.copy(
            evidence = resolved.evidence + " " + extra.joinToString(" ")
        )
    }

    private suspend fun collectLookup(
        source: String,
        exactIdentity: Boolean,
        errors: ConcurrentLinkedQueue<String>,
        lookup: suspend () -> SourceLookup?
    ): Pair<String, SourceLookup>? {
        return try {
            val result = lookup() ?: return null
            if (result.type == MangaType.UNKNOWN) return null
            source to result.copy(exactIdentity = exactIdentity && result.exactIdentity)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errors.add("$source unavailable (${failure.javaClass.simpleName})")
            null
        }
    }

    /**
     * MangaDex is queried only to resolve external identifiers. The match is
     * accepted only when links.al exactly equals the AniList media ID.
     */
    private suspend fun resolveMangaDexLinks(media: AniMedia): MangaDexResolution {
        val titles = (media.titleAliases + listOf(media.title, media.nativeTitle))
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(::normalizeTitle)
            .take(MAX_TITLE_ALIASES)

        if (titles.isEmpty()) {
            return MangaDexResolution(null, false, "No AniList title aliases were available for identity resolution.")
        }

        val matched = linkedMapOf<String, MangaDexLinks>()
        for (title in titles) {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("api.mangadex.org")
                .addPathSegment("manga")
                .addQueryParameter("title", title)
                .addQueryParameter("limit", "10")
                .addQueryParameter("contentRating[]", "safe")
                .addQueryParameter("contentRating[]", "suggestive")
                .build()
            val request = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .build()
            val root = execute("mangadex", request) ?: continue
            val rows = root.optJSONArray("data") ?: continue
            for (index in 0 until rows.length()) {
                val attrs = rows.optJSONObject(index)?.optJSONObject("attributes") ?: continue
                val links = attrs.optJSONObject("links") ?: continue
                if (links.optString("al") != media.id.toString()) continue

                val parsed = MangaDexLinks(
                    malId = positiveId(links.optString("mal")),
                    mangaUpdatesId = positiveId(links.optString("mu")),
                    kitsuReference = links.optString("kt").takeIf {
                        it.isNotBlank() && !it.equals("null", ignoreCase = true)
                    }
                )
                matched[parsed.signature()] = parsed
            }
            if (matched.isNotEmpty()) break
        }

        return when (matched.size) {
            0 -> MangaDexResolution(null, false, "No MangaDex record with an exact AniList cross-link was found.")
            1 -> MangaDexResolution(
                matched.values.first(),
                false,
                "External IDs resolved through a MangaDex record linked to AniList ${media.id}."
            )
            else -> MangaDexResolution(
                null,
                true,
                "Multiple MangaDex records linked to the same AniList ID expose different external IDs."
            )
        }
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
        val type = explicitType(record.opt("type"))
        if (type == MangaType.UNKNOWN) return null
        return SourceLookup(type, true, "explicit Jikan type for MAL ID $malId")
    }

    private suspend fun getMangaUpdatesType(seriesId: Int): SourceLookup? {
        val request = Request.Builder()
            .url("$MANGA_UPDATES_BASE/series/$seriesId")
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()
        val root = execute("mangaupdates", request) ?: return null
        val record = root.optJSONObject("record") ?: root
        val type = explicitType(record.opt("type")).takeIf { it != MangaType.UNKNOWN }
            ?: explicitType(root.opt("type"))
        if (type == MangaType.UNKNOWN) return null
        return SourceLookup(type, true, "explicit MangaUpdates series type for series ID $seriesId")
    }

    /**
     * Title lookup is a last-resort candidate resolver only. It requires one
     * exact normalized title + a matching publication year and never counts as
     * exact-ID evidence on its own.
     */
    private suspend fun searchMangaUpdatesByExactTitleAndYear(media: AniMedia): SourceLookup? {
        val year = media.year.toIntOrNull() ?: return null
        val aliases = (media.titleAliases + listOf(media.title, media.nativeTitle))
            .map(::normalizeTitle)
            .filter(String::isNotBlank)
            .toSet()
        if (aliases.isEmpty()) return null

        val queries = (media.titleAliases + listOf(media.title, media.nativeTitle))
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinctBy(::normalizeTitle)
            .take(MAX_TITLE_ALIASES)

        for (query in queries) {
            val payload = JSONObject()
                .put("search", query)
                .put("stype", "title")
                .put("page", 1)
                .put("perpage", 10)
            val request = Request.Builder()
                .url("$MANGA_UPDATES_BASE/series/search")
                .post(payload.toString().toRequestBody(JSON_TYPE))
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .build()
            val root = execute("mangaupdates", request) ?: continue
            val rows = root.optJSONArray("results") ?: root.optJSONArray("data") ?: JSONArray()
            val candidates = (0 until rows.length()).mapNotNull { index ->
                val outer = rows.optJSONObject(index) ?: return@mapNotNull null
                val record = outer.optJSONObject("record") ?: outer
                val title = record.optString("title").trim()
                if (normalizeTitle(title) !in aliases) return@mapNotNull null
                val recordYear = record.optString("year").toIntOrNull() ?: return@mapNotNull null
                if (kotlin.math.abs(recordYear - year) > 1) return@mapNotNull null
                val id = record.optInt("series_id").takeIf { it > 0 }
                    ?: record.optInt("id").takeIf { it > 0 }
                    ?: return@mapNotNull null
                val type = explicitType(record.opt("type")).takeIf { it != MangaType.UNKNOWN }
                    ?: explicitType(outer.opt("type"))
                if (type == MangaType.UNKNOWN) return@mapNotNull null
                Triple(id, type, title)
            }.distinctBy { it.first }

            if (candidates.size == 1) {
                val (id, type, title) = candidates.single()
                return SourceLookup(
                    type,
                    false,
                    "unique exact title/year candidate '$title' ($year), MangaUpdates series ID $id; not an exact-ID vote"
                )
            }
            if (candidates.size > 1) return null
        }
        return null
    }

    private suspend fun getKitsuType(reference: String): SourceLookup? {
        val request = if (reference.all(Char::isDigit)) {
            Request.Builder()
                .url("$KITSU_BASE/manga/$reference")
                .get()
                .header("Accept", JSON_API)
                .header("User-Agent", USER_AGENT)
                .build()
        } else {
            val url = HttpUrl.Builder()
                .scheme("https")
                .host("kitsu.io")
                .addPathSegments("api/edge/manga")
                .addQueryParameter("filter[slug]", reference)
                .addQueryParameter("page[limit]", "5")
                .build()
            Request.Builder()
                .url(url)
                .get()
                .header("Accept", JSON_API)
                .header("User-Agent", USER_AGENT)
                .build()
        }

        val root = execute("kitsu", request) ?: return null
        val data = root.opt("data")
        val records = when (data) {
            is JSONObject -> listOf(data)
            is JSONArray -> (0 until data.length()).mapNotNull { data.optJSONObject(it) }
            else -> emptyList()
        }
        val exact = records.filter { record ->
            reference.all(Char::isDigit) ||
                record.optJSONObject("attributes")?.optString("slug") == reference
        }
        if (exact.size != 1) return null

        val attrs = exact.single().optJSONObject("attributes") ?: return null
        val type = explicitType(attrs.opt("mangaType"))
        if (type == MangaType.UNKNOWN) return null
        return SourceLookup(type, true, "explicit Kitsu mangaType for linked Kitsu ID/slug '$reference'")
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

    private fun requestInterval(provider: String): Long = when (provider) {
        "jikan" -> JIKAN_INTERVAL_MS
        "mangaupdates" -> MANGA_UPDATES_INTERVAL_MS
        "mangadex" -> MANGADEX_INTERVAL_MS
        "kitsu" -> KITSU_INTERVAL_MS
        else -> DEFAULT_INTERVAL_MS
    }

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

    private fun cacheKey(id: Int) = "manga-type-v5-$id"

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
        private const val MANGA_UPDATES_BASE = "https://api.mangaupdates.com/v1"
        private const val KITSU_BASE = "https://kitsu.io/api/edge"
        private const val USER_AGENT = "Ryko-Android/1.0 (Manga classification; source attribution: MangaUpdates)"
        private const val JSON_API = "application/vnd.api+json"
        private const val MAX_PARALLEL_TITLES = 3
        private const val MAX_TITLE_ALIASES = 4
        private const val MAX_HTTP_ATTEMPTS = 3
        private const val BASE_RETRY_DELAY_MS = 800L
        private const val MAX_RETRY_DELAY_MS = 8_000L
        private const val JIKAN_INTERVAL_MS = 1_100L
        private const val MANGA_UPDATES_INTERVAL_MS = 1_000L
        private const val MANGADEX_INTERVAL_MS = 500L
        private const val KITSU_INTERVAL_MS = 400L
        private const val DEFAULT_INTERVAL_MS = 500L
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
