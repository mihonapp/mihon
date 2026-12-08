package com.ryko.app.data.anilist

import android.content.Context
import com.ryko.app.data.news.AniListCacheEntity
import com.ryko.app.data.news.RykoNewsDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class AniMedia(
    val id: Int, val type: String, val title: String, val nativeTitle: String,
    val cover: String, val banner: String, val description: String, val format: String,
    val status: String, val score: String, val episodes: String, val chapters: String,
    val genres: List<String>, val year: String,
    val airingAt: Long?, val airingEpisode: Int?, val trailerUrl: String?,
    val externalLinks: List<AniExternalLink> = emptyList(),
    val tags: List<AniTag> = emptyList(),
    val idMal: Int? = null,
    val titleAliases: List<String> = emptyList()
)
data class AniCharacter(
    val id: Int, val name: String, val nativeName: String, val image: String,
    val role: String, val description: String, val gender: String, val age: String
)
data class AniRelation(val id: Int, val type: String, val title: String, val cover: String, val relation: String)
data class AniExternalLink(val site: String, val url: String, val type: String)
data class AniTag(val name: String, val rank: Int)

data class AniMediaRanking(val rank: Int, val type: String, val context: String, val year: Int?, val season: String?, val allTime: Boolean)
data class AniMediaTrend(val date: Long, val trending: Int)
data class AniMediaAiringTrend(val episode: Int, val date: Long, val averageScore: Int?, val inProgress: Int?)
data class AniMediaScoreSlice(val score: Int, val amount: Int)
data class AniMediaStatusSlice(val status: String, val amount: Int)
data class AniMediaStats(
    val rankings: List<AniMediaRanking>,
    val recentActivity: List<AniMediaTrend>,
    val airingProgression: List<AniMediaAiringTrend>,
    val scoreDistribution: List<AniMediaScoreSlice>,
    val statusDistribution: List<AniMediaStatusSlice>
)
data class AniCharacterProfile(
    val id: Int, val name: String, val nativeName: String, val aliases: List<String>,
    val image: String, val description: String, val gender: String, val age: String,
    val birthday: String, val favourites: Int, val appearances: List<AniRelation>
)

object AniListClient {
    private const val HOME_TTL = 30L * 60L * 1000L
    private const val SEARCH_TTL = 15L * 60L * 1000L
    private const val DETAIL_TTL = 24L * 60L * 60L * 1000L
    @Volatile private var database: RykoNewsDatabase? = null
    private val requestLocks = ConcurrentHashMap<String, Mutex>()
    private val memoryCache = ConcurrentHashMap<String, AniListCacheEntity>()

    fun initialize(context: Context) {
        database = RykoNewsDatabase.get(context.applicationContext)
    }

    private const val ENDPOINT = "https://graphql.anilist.co"
    private const val D = "@D"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()
    private const val MEDIA_FIELDS = """
        id idMal type title { romaji english native } coverImage { large extraLarge } bannerImage
        description(asHtml: false) format status averageScore episodes chapters genres startDate { year }
        synonyms
        externalLinks { site url type }
        trailer { id site } nextAiringEpisode { airingAt episode }
    """

    suspend fun discover(type: String, sort: String = "TRENDING_DESC", page: Int = 1, forceRefresh: Boolean = false): List<AniMedia> {
        val query = """
            query(@Dtype: MediaType!, @Dsort: [MediaSort], @Dpage: Int!) {
              Page(page: @Dpage, perPage: 18) {
                media(type: @Dtype, sort: @Dsort, isAdult: false) { $MEDIA_FIELDS }
              }
            }
        """.trimIndent().replace(D, "$")
        val vars = JSONObject().put("type", type).put("sort", JSONArray().put(sort)).put("page", page)
        return request(query, vars, HOME_TTL, forceRefresh) { root ->
            val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
            (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toMedia() }
        }
    }

    suspend fun mediaBanners(type: String, ids: List<Int>): Map<Int, String> {
        val uniqueIds = ids.distinct().filter { it > 0 }.take(50)
        if (uniqueIds.isEmpty()) return emptyMap()
        val query = """
            query(@Dids: [Int!]!, @Dtype: MediaType!) {
              Page(page: 1, perPage: 50) {
                media(id_in: @Dids, type: @Dtype, isAdult: false) {
                  id
                  bannerImage
                  coverImage { extraLarge large }
                }
              }
            }
        """.trimIndent().replace(D, "$")
        val variables = JSONObject().put("ids", JSONArray(uniqueIds)).put("type", type)
        return request(query, variables, HOME_TTL) { root ->
            val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
            buildMap {
                for (index in 0 until rows.length()) {
                    val row = rows.optJSONObject(index) ?: continue
                    val cover = row.optJSONObject("coverImage")
                    val banner = row.optString("bannerImage").takeIf { it.startsWith("https://") }
                        ?: cover?.optString("extraLarge")?.takeIf { it.startsWith("https://") }
                        ?: cover?.optString("large")?.takeIf { it.startsWith("https://") }
                    if (!banner.isNullOrBlank()) put(row.optInt("id"), banner)
                }
            }
        }
    }

    suspend fun mediaTitles(type: String, ids: List<Int>): Map<Int, String> {
        if (ids.isEmpty()) return emptyMap()
        val uniqueIds = ids.distinct().filter { it > 0 }.take(50)
        if (uniqueIds.isEmpty()) return emptyMap()
        val query = """
            query(@Dids: [Int!]!, @Dtype: MediaType!) {
              Page(page: 1, perPage: 50) {
                media(id_in: @Dids, type: @Dtype, isAdult: false) {
                  id
                  title { romaji english }
                }
              }
            }
        """.trimIndent().replace(D, "$")
        val variables = JSONObject().put("ids", JSONArray(uniqueIds)).put("type", type)
        return request(query, variables, HOME_TTL) { root ->
            val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
            buildMap {
                for (index in 0 until rows.length()) {
                    val row = rows.optJSONObject(index) ?: continue
                    val title = row.optJSONObject("title")
                    val value = title?.optString("english").takeUnless { it.isNullOrBlank() }
                        ?: title?.optString("romaji").orEmpty()
                    if (value.isNotBlank()) put(row.optInt("id"), value)
                }
            }
        }
    }

    suspend fun search(type: String?, queryText: String, page: Int = 1, forceRefresh: Boolean = false): List<AniMedia> {
        if (queryText.isBlank()) return emptyList()
        val typeDeclaration = if (type == null) "" else ", @Dtype: MediaType!"
        val typeArgument = if (type == null) "" else "type: @Dtype,"
        val query = """
            query(@Dsearch: String!, @Dpage: Int!$typeDeclaration) {
              Page(page: @Dpage, perPage: 24) {
                media(search: @Dsearch, $typeArgument isAdult: false, sort: [SEARCH_MATCH]) { $MEDIA_FIELDS }
              }
            }
        """.trimIndent().replace(D, "$")
        val vars = JSONObject().put("search", queryText).put("page", page)
        if (type != null) vars.put("type", type)
        return request(query, vars, SEARCH_TTL, forceRefresh) { root ->
            val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
            (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toMedia() }
        }
    }


    suspend fun media(id: Int, forceRefresh: Boolean = false): Pair<AniMedia?, Pair<List<AniCharacter>, List<AniRelation>>> {
        val query = """
            query(@Did: Int!) {
              Media(id: @Did) {
                $MEDIA_FIELDS
                tags { name rank }
                characters(sort: [ROLE, RELEVANCE], perPage: 20) {
                  edges { role node { id name { full native } image { large } description(asHtml: false) gender age } }
                }
                relations {
                  edges { relationType node { id type title { romaji english } coverImage { large } } }
                }
              }
            }
        """.trimIndent().replace(D, "$")
        return request(query, JSONObject().put("id", id), DETAIL_TTL, forceRefresh) { root ->
            val media = root.optJSONObject("data")?.optJSONObject("Media")
            val chars = mutableListOf<AniCharacter>()
            val edges = media?.optJSONObject("characters")?.optJSONArray("edges") ?: JSONArray()
            for (i in 0 until edges.length()) {
                val edge = edges.optJSONObject(i) ?: continue
                val node = edge.optJSONObject("node") ?: continue
                val name = node.optJSONObject("name")
                chars += AniCharacter(node.optInt("id"), name?.optString("full").orEmpty(),
                    name?.optString("native").orEmpty(), node.optJSONObject("image")?.optString("large").orEmpty(),
                    edge.optString("role"), node.optString("description"), node.optString("gender"), node.optString("age"))
            }
            val relations = mutableListOf<AniRelation>()
            val relationEdges = media?.optJSONObject("relations")?.optJSONArray("edges") ?: JSONArray()
            for (i in 0 until relationEdges.length()) {
                val edge = relationEdges.optJSONObject(i) ?: continue
                val node = edge.optJSONObject("node") ?: continue
                val title = node.optJSONObject("title")
                relations += AniRelation(node.optInt("id"), node.optString("type"),
                    title?.optString("english").takeUnless { it.isNullOrBlank() } ?: title?.optString("romaji").orEmpty(),
                    node.optJSONObject("coverImage")?.optString("large").orEmpty(),
                    edge.optString("relationType").replace('_', ' ').lowercase())
            }
            media?.toMedia() to (chars to relations)
        }
    }


    suspend fun mediaStats(id: Int, forceRefresh: Boolean = false): AniMediaStats {
        // Keep this query aligned with AniSync's GetMediaStats.graphql. In particular,
        // MediaTrend has no "watching" field; episode progression comes from the
        // releasing=true connection and uses weightedScore + inProgress.
        val query = """
            query(@Did: Int) {
              Media(id: @Did) {
                rankings {
                  rank type year season allTime context
                }
                trends(sort: [ID_DESC], perPage: 25) {
                  nodes { date trending }
                }
                airingTrends: trends(releasing: true, sort: [EPISODE_DESC], perPage: 25) {
                  nodes {
                    episode
                    date
                    averageScore: weightedScore
                    inProgress
                  }
                }
                stats {
                  scoreDistribution { score amount }
                  statusDistribution { status amount }
                }
              }
            }
        """.trimIndent().replace(D, "$")
        return request(query, JSONObject().put("id", id), DETAIL_TTL, forceRefresh) { root ->
            val node = root.optJSONObject("data")?.optJSONObject("Media") ?: JSONObject()
            val rankingsJson = node.optJSONArray("rankings") ?: JSONArray()
            val rankings = (0 until rankingsJson.length()).mapNotNull { i ->
                val item = rankingsJson.optJSONObject(i) ?: return@mapNotNull null
                AniMediaRanking(
                    rank = item.optInt("rank"),
                    type = item.optString("type"),
                    context = item.optString("context"),
                    year = item.optInt("year").takeIf { it > 0 },
                    season = item.optString("season").takeIf { it.isNotBlank() },
                    allTime = item.optBoolean("allTime")
                )
            }
            val activityNodes = node.optJSONObject("trends")?.optJSONArray("nodes") ?: JSONArray()
            val activity = (0 until activityNodes.length()).mapNotNull { i ->
                val item = activityNodes.optJSONObject(i) ?: return@mapNotNull null
                AniMediaTrend(item.optLong("date"), item.optInt("trending"))
            }.sortedBy { it.date }

            val airingNodes = node.optJSONObject("airingTrends")?.optJSONArray("nodes") ?: JSONArray()
            val airing = (0 until airingNodes.length()).mapNotNull { i ->
                val item = airingNodes.optJSONObject(i) ?: return@mapNotNull null
                val episode = item.optInt("episode").takeIf { it > 0 } ?: return@mapNotNull null
                AniMediaAiringTrend(
                    episode = episode,
                    date = item.optLong("date"),
                    averageScore = item.optInt("averageScore").takeIf { it > 0 },
                    inProgress = item.optInt("inProgress").takeIf { it > 0 }
                )
            }.groupBy { it.episode }
                .map { (_, rows) -> rows.maxBy { it.date } }
                .sortedBy { it.episode }

            val stats = node.optJSONObject("stats") ?: JSONObject()
            val scoreJson = stats.optJSONArray("scoreDistribution") ?: JSONArray()
            val scores = (0 until scoreJson.length()).mapNotNull { i ->
                scoreJson.optJSONObject(i)?.let { AniMediaScoreSlice(it.optInt("score"), it.optInt("amount")) }
            }
            val statusJson = stats.optJSONArray("statusDistribution") ?: JSONArray()
            val statuses = (0 until statusJson.length()).mapNotNull { i ->
                statusJson.optJSONObject(i)?.let { AniMediaStatusSlice(it.optString("status"), it.optInt("amount")) }
            }
            AniMediaStats(rankings, activity, airing, scores, statuses)
        }
    }

    suspend fun character(id: Int, forceRefresh: Boolean = false): AniCharacterProfile? {
        val query = """
            query(@Did: Int!) {
              Character(id: @Did) {
                id name { full native alternative }
                image { large }
                description(asHtml: false)
                gender age dateOfBirth { year month day }
                favourites
                media(sort: POPULARITY_DESC, perPage: 20) {
                  edges {
                    characterRole
                    node { id type title { romaji english } coverImage { large } }
                  }
                }
              }
            }
        """.trimIndent().replace(D, "$")
        return request(query, JSONObject().put("id", id), DETAIL_TTL, forceRefresh) { root ->
            val node = root.optJSONObject("data")?.optJSONObject("Character") ?: return@request null
            val name = node.optJSONObject("name")
            val dob = node.optJSONObject("dateOfBirth")
            val birthday = listOf(dob?.optInt("month")?.takeIf { it > 0 }?.toString(),
                dob?.optInt("day")?.takeIf { it > 0 }?.toString()).filterNotNull().joinToString("/")
            val aliasesArray = name?.optJSONArray("alternative")
            val aliases = if (aliasesArray == null) emptyList() else
                (0 until aliasesArray.length()).map { aliasesArray.optString(it) }.filter { it.isNotBlank() }
            val appearances = mutableListOf<AniRelation>()
            val edges = node.optJSONObject("media")?.optJSONArray("edges") ?: JSONArray()
            for (i in 0 until edges.length()) {
                val edge = edges.optJSONObject(i) ?: continue
                val media = edge.optJSONObject("node") ?: continue
                val title = media.optJSONObject("title")
                appearances += AniRelation(media.optInt("id"), media.optString("type"),
                    title?.optString("english").takeUnless { it.isNullOrBlank() } ?: title?.optString("romaji").orEmpty(),
                    media.optJSONObject("coverImage")?.optString("large").orEmpty(),
                    edge.optString("characterRole").replace('_', ' ').lowercase())
            }
            AniCharacterProfile(node.optInt("id"), name?.optString("full").orEmpty(),
                name?.optString("native").orEmpty(), aliases, node.optJSONObject("image")?.optString("large").orEmpty(),
                node.optString("description"), node.optString("gender"), node.optString("age"),
                birthday, node.optInt("favourites"), appearances)
        }
    }

    private suspend fun <T> request(
        query: String,
        variables: JSONObject,
        ttlMillis: Long = DETAIL_TTL,
        forceRefresh: Boolean = false,
        parse: (JSONObject) -> T
    ): T = withContext(Dispatchers.IO) {
        val requestPayload = JSONObject().put("query", query).put("variables", variables)
        val cacheKey = MessageDigest.getInstance("SHA-256")
            .digest(requestPayload.toString().toByteArray())
            .joinToString("") { byte -> "%02x".format(byte) }
        val lock = requestLocks.getOrPut(cacheKey) { Mutex() }
        lock.withLock {
            val now = System.currentTimeMillis()
            val dao = database?.newsDao()
            if (!forceRefresh) {
                val cached = memoryCache[cacheKey] ?: dao?.getAniListCache(cacheKey)?.also { memoryCache[cacheKey] = it }
                if (cached != null && cached.expiresAt > now) {
                    return@withLock parse(JSONObject(cached.payload))
                }
            } else {
                memoryCache.remove(cacheKey)
                dao?.deleteAniListCache(cacheKey)
            }

            val request = Request.Builder().url(ENDPOINT)
                .post(requestPayload.toString().toRequestBody(jsonType))
                .header("Accept", "application/json").header("User-Agent", "Ryko-Android/1.0").build()
            http.newCall(request).execute().use { response ->
                if (response.code == 429) throw IllegalStateException("AniList is busy. Please wait a moment and try again.")
                if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
                val body = response.body?.string().orEmpty()
                val result = JSONObject(body)
                if (result.has("errors")) {
                    val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                    throw IllegalStateException(message ?: "AniList returned an error.")
                }
                val entry = AniListCacheEntity(cacheKey, body, now, now + ttlMillis)
                memoryCache[cacheKey] = entry
                dao?.saveAniListCache(entry)
                if (memoryCache.size > 120) {
                    memoryCache.entries.removeIf { it.value.expiresAt <= now }
                }
                parse(result)
            }
        }
    }

    private fun JSONObject.toMedia(): AniMedia {
        val title = optJSONObject("title")
        val cover = optJSONObject("coverImage")
        val scoreValue = optInt("averageScore")
        return AniMedia(optInt("id"), optString("type", "ANIME"),
            title?.optString("english").takeUnless { it.isNullOrBlank() } ?: title?.optString("romaji").orEmpty(),
            title?.optString("native").orEmpty(),
            cover?.optString("extraLarge").takeUnless { it.isNullOrBlank() } ?: cover?.optString("large").orEmpty(),
            optString("bannerImage"), optString("description"), optString("format").replace('_', ' '),
            optString("status").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            if (scoreValue > 0) "$scoreValue%" else "—",
            optInt("episodes").takeIf { it > 0 }?.toString() ?: "—",
            optInt("chapters").takeIf { it > 0 }?.toString() ?: "—",
            optJSONArray("genres").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) } },
            optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 }?.toString() ?: "—",
            optJSONObject("nextAiringEpisode")?.optLong("airingAt")?.takeIf { it > 0 },
            optJSONObject("nextAiringEpisode")?.optInt("episode")?.takeIf { it > 0 },
            optJSONObject("trailer")?.let { trailer ->
                val id = trailer.optString("id")
                when (trailer.optString("site").lowercase()) {
                    "youtube" -> "https://www.youtube.com/watch?v=$id"
                    "dailymotion" -> "https://www.dailymotion.com/video/$id"
                    else -> null
                }
            },
            optJSONArray("externalLinks")?.let { links ->
                (0 until links.length()).mapNotNull { index ->
                    val link = links.optJSONObject(index) ?: return@mapNotNull null
                    val site = link.optString("site").trim()
                    val url = link.optString("url").trim()
                    if (site.isBlank() || url.isBlank() || !url.startsWith("https://")) null
                    else AniExternalLink(site, url, link.optString("type"))
                }
            }.orEmpty(),
            optJSONArray("tags")?.let { tagArray ->
                (0 until tagArray.length()).mapNotNull { index ->
                    val tag = tagArray.optJSONObject(index) ?: return@mapNotNull null
                    val name = tag.optString("name").trim()
                    if (name.isBlank()) null else AniTag(name, tag.optInt("rank").coerceIn(0, 100))
                }
            }.orEmpty(),
            optInt("idMal").takeIf { it > 0 },
            (
                listOf(
                    title?.optString("english"),
                    title?.optString("romaji"),
                    title?.optString("native")
                ).filterNotNull() +
                    (optJSONArray("synonyms")?.let { synonyms ->
                        (0 until synonyms.length()).map { synonyms.optString(it) }
                    } ?: emptyList())
                ).map(String::trim).filter(String::isNotBlank).distinct())
    }
}
