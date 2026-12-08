package mihon.desktop.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import eu.kanade.tachiyomi.network.POST
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.genre.searchGenre
import mihon.desktop.ui.util.ContentFilterConfig
import okhttp3.MediaType.Companion.toMediaType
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
    private val container: DesktopAppContainer,
    private val scope: CoroutineScope,
) {
    var rows by mutableStateOf<List<RecommendationRow>>(emptyList())
        private set

    private var loadedSeeds: RecommendationSeeds? = null
    private var jobs: List<Job> = emptyList()

    fun load(seeds: RecommendationSeeds) {
        if (seeds == loadedSeeds) return
        loadedSeeds = seeds
        jobs.forEach { it.cancel() }

        val newRows = mutableListOf(RecommendationRow(TRENDING_KEY, "Em alta agora", null))
        val fetches = mutableMapOf<String, suspend () -> List<RecommendedItem>>()
        fetches[TRENDING_KEY] = { trending() }
        seeds.recentTitles.forEach { title ->
            val key = "read:$title"
            newRows += RecommendationRow(key, "Porque você leu $title", null)
            fetches[key] = { anilistRecommendations(title) }
        }
        seeds.genres.forEach { genre -> newRows += RecommendationRow("genre:$genre", "Mais de $genre", null) }
        val popularSources = seeds.sources.take(SOURCE_ATTEMPTS)
        popularSources.firstOrNull()?.let { newRows += RecommendationRow(POPULAR_KEY, "Popular em ${it.name}", null) }
        rows = newRows

        val anilistJobs = fetches.map { (key, fetch) -> scope.launch { finish(key, attempt(fetch)) } }
        val genreJobs = seeds.genres.map { genre ->
            scope.launch {
                loadSourceRow("genre:$genre", seeds.sources, rowTitle = { null }) { page ->
                    searchGenre(genre, page, seeds.contentFilter)
                }
            }
        }
        val popularJob = scope.launch {
            loadSourceRow(POPULAR_KEY, popularSources, rowTitle = { "Popular em ${it.name}" }) { page ->
                getPopularManga(page)
            }
        }
        jobs = anilistJobs + genreJobs + popularJob
    }

    /**
     * Tries the preferred sources in turn and keeps the first that lists something, showing each page as it
     * arrives. A non-null [rowTitle] renames the row after the source that answered.
     */
    private suspend fun loadSourceRow(
        key: String,
        sources: List<CatalogueSource>,
        rowTitle: (CatalogueSource) -> String?,
        fetchPage: suspend CatalogueSource.(page: Int) -> MangasPage,
    ) {
        for (source in sources.take(SOURCE_ATTEMPTS)) {
            val found = mutableListOf<RecommendedItem>()
            for (page in 1..SOURCE_PAGES) {
                val result = attempt { source.fetchPage(page) } ?: break
                found += result.mangas.map { it.toRecommendation(source.id) }
                if (found.isNotEmpty()) show(key, found.toList(), rowTitle(source))
                if (!result.hasNextPage) break
            }
            if (found.isNotEmpty()) return
        }
        finish(key, null)
    }

    private fun show(key: String, items: List<RecommendedItem>, title: String?) {
        rows = rows.map { if (it.key == key) it.copy(title = title ?: it.title, items = items) else it }
    }

    /** A row that fails or finds nothing is dropped, without bothering the reader with an error. */
    private fun finish(key: String, items: List<RecommendedItem>?) {
        rows = if (items.isNullOrEmpty()) {
            rows.filterNot { it.key == key }
        } else {
            rows.map { if (it.key == key) it.copy(items = items) else it }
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
        val response = container.networkHelper.client.newCall(POST(ANILIST_URL, body = body)).awaitSuccess()
        val root = response.use { container.json.parseToJsonElement(it.body.string()).jsonObject }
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
