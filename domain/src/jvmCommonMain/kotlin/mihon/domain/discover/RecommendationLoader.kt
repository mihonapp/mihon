package mihon.domain.discover

import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody

private const val ANILIST_URL = "https://graphql.anilist.co"
private const val SOURCE_ATTEMPTS = 3
private const val SOURCE_PAGES = 5
private const val RECOMMENDATIONS_LIMIT = 75
private const val TRENDING_LIMIT = 100
private const val POPULAR_KEY = "popular"
private const val TRENDING_KEY = "trending"

private const val ANILIST_MEDIA_FIELDS = "title { romaji english } coverImage { large } genres isAdult"

// AniList serves at most 50 entries per page, so each query asks for two pages under aliases.
private val ANILIST_PAGES = listOf("first", "second")

private val RECOMMENDATIONS_QUERY = """
    query (${'$'}search: String) {
      Media(search: ${'$'}search, type: MANGA, isAdult: false) {
        first: recommendations(sort: RATING_DESC, page: 1, perPage: 50) {
          nodes { mediaRecommendation { $ANILIST_MEDIA_FIELDS } }
        }
        second: recommendations(sort: RATING_DESC, page: 2, perPage: 50) {
          nodes { mediaRecommendation { $ANILIST_MEDIA_FIELDS } }
        }
      }
    }
""".trimIndent()

private val TRENDING_QUERY = """
    query {
      first: Page(page: 1, perPage: 50) {
        media(type: MANGA, sort: TRENDING_DESC, isAdult: false) { $ANILIST_MEDIA_FIELDS }
      }
      second: Page(page: 2, perPage: 50) {
        media(type: MANGA, sort: TRENDING_DESC, isAdult: false) { $ANILIST_MEDIA_FIELDS }
      }
    }
""".trimIndent()

/** What the rows are built from. Loading starts over only when this changes. */
data class RecommendationSeeds(
    val recentTitles: List<String>,
    val genres: List<String>,
    /** Installed sources, already in language priority order. */
    val sources: List<CatalogueSource>,
    val contentFilter: ContentFilterConfig,
)

/** Kept above the tabs so that coming back to the home screen does not fetch everything again. */
class HomeRecommendationsState(
    private val client: OkHttpClient,
    private val json: Json,
    private val scope: CoroutineScope,
) {
    private val _rows = MutableStateFlow<List<RecommendationRow>>(emptyList())
    val rows: StateFlow<List<RecommendationRow>> = _rows.asStateFlow()

    private var loadedSeeds: RecommendationSeeds? = null
    private var jobs: List<Job> = emptyList()

    fun load(seeds: RecommendationSeeds) {
        if (seeds == loadedSeeds) return
        loadedSeeds = seeds
        jobs.forEach { it.cancel() }

        val newRows = mutableListOf(RecommendationRow(TRENDING_KEY, RecommendationReason.Trending, null))
        val fetches = mutableMapOf<String, suspend () -> List<RecommendedItem>>()
        fetches[TRENDING_KEY] = { trending() }
        seeds.recentTitles.forEach { title ->
            val key = "read:$title"
            newRows += RecommendationRow(key, RecommendationReason.BecauseYouRead(title), null)
            fetches[key] = { anilistRecommendations(title) }
        }
        seeds.genres.forEach { genre ->
            newRows += RecommendationRow("genre:$genre", RecommendationReason.MoreOfGenre(genre), null)
        }
        val popularSources = seeds.sources.take(SOURCE_ATTEMPTS)
        popularSources.firstOrNull()?.let {
            newRows += RecommendationRow(POPULAR_KEY, RecommendationReason.PopularIn(it.name), null)
        }
        _rows.value = newRows

        val anilistJobs = fetches.map { (key, fetch) -> scope.launch { finish(key, attempt(fetch)) } }
        val genreJobs = seeds.genres.map { genre ->
            scope.launch {
                loadSourceRow("genre:$genre", seeds.sources, rowReason = { null }) { page ->
                    searchGenre(genre, page, seeds.contentFilter)
                }
            }
        }
        val popularJob = scope.launch {
            loadSourceRow(
                POPULAR_KEY,
                popularSources,
                rowReason = { RecommendationReason.PopularIn(it.name) },
            ) { page ->
                getPopularManga(page)
            }
        }
        jobs = anilistJobs + genreJobs + popularJob
    }

    /**
     * Tries the preferred sources in turn and keeps the first that lists something, showing each page as it
     * arrives. A non-null [rowReason] renames the row after the source that answered.
     */
    private suspend fun loadSourceRow(
        key: String,
        sources: List<CatalogueSource>,
        rowReason: (CatalogueSource) -> RecommendationReason?,
        fetchPage: suspend CatalogueSource.(page: Int) -> MangasPage,
    ) {
        for (source in sources.take(SOURCE_ATTEMPTS)) {
            val found = mutableListOf<RecommendedItem>()
            for (page in 1..SOURCE_PAGES) {
                val result = attempt { source.fetchPage(page) } ?: break
                found += result.mangas.map { it.toRecommendation(source.id) }
                if (found.isNotEmpty()) show(key, found.toList(), rowReason(source))
                if (!result.hasNextPage) break
            }
            if (found.isNotEmpty()) return
        }
        finish(key, null)
    }

    private fun show(key: String, items: List<RecommendedItem>, reason: RecommendationReason?) {
        _rows.value = _rows.value.map { row ->
            if (row.key == key) row.copy(reason = reason ?: row.reason, items = items) else row
        }
    }

    /** A row that fails or finds nothing is dropped, without bothering the reader with an error. */
    private fun finish(key: String, items: List<RecommendedItem>?) {
        _rows.value = if (items.isNullOrEmpty()) {
            _rows.value.filterNot { it.key == key }
        } else {
            _rows.value.map { if (it.key == key) it.copy(items = items) else it }
        }
    }

    private suspend fun <T> attempt(fetch: suspend () -> T): T? {
        return try {
            withContext(Dispatchers.IO) { fetch() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun anilistRecommendations(title: String): List<RecommendedItem> {
        val media = queryAnilist(RECOMMENDATIONS_QUERY, title)["Media"]?.jsonObject
        val nodes = ANILIST_PAGES.flatMap { alias ->
            media?.get(alias)?.jsonObject?.get("nodes")?.jsonArray.orEmpty()
        }
        return nodes
            .mapNotNull { node -> (node.jsonObject["mediaRecommendation"] as? JsonObject)?.toRecommendation() }
            .take(RECOMMENDATIONS_LIMIT)
    }

    private suspend fun trending(): List<RecommendedItem> {
        val data = queryAnilist(TRENDING_QUERY, search = null)
        val media = ANILIST_PAGES.flatMap { alias -> data[alias]?.jsonObject?.get("media")?.jsonArray.orEmpty() }
        return media
            .mapNotNull { (it as? JsonObject)?.toRecommendation() }
            .take(TRENDING_LIMIT)
    }

    private suspend fun queryAnilist(query: String, search: String?): JsonObject {
        val payload = buildJsonObject {
            put("query", query)
            putJsonObject("variables") { if (search != null) put("search", search) }
        }
        val body = payload.toString().toRequestBody("application/json".toMediaType())
        val response = client.newCall(POST(ANILIST_URL, body = body)).awaitSuccess()
        val root = response.use { json.parseToJsonElement(it.body.string()).jsonObject }
        return root["data"]?.jsonObject ?: JsonObject(emptyMap())
    }
}

private fun SManga.toRecommendation(sourceId: Long) = RecommendedItem(
    title = title,
    coverUrl = thumbnail_url,
    genre = genre,
    target = RecommendationTarget.Source(sourceId, this),
)

/** Titles from AniList are not in any source yet, so opening one searches for it. */
private fun JsonObject.toRecommendation(): RecommendedItem? {
    if (this["isAdult"]?.jsonPrimitive?.booleanOrNull == true) return null

    val titles = this["title"]?.jsonObject
    val name = titles?.get("english")?.jsonPrimitive?.contentOrNull
        ?: titles?.get("romaji")?.jsonPrimitive?.contentOrNull
        ?: return null
    return RecommendedItem(
        title = name,
        coverUrl = this["coverImage"]?.jsonObject?.get("large")?.jsonPrimitive?.contentOrNull,
        genre = this["genres"]?.jsonArray?.joinToString(", ") { it.jsonPrimitive.content },
        target = RecommendationTarget.Search(name),
    )
}
