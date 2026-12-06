package com.ryko.app.data.anilist

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AniMedia(
    val id: Int, val type: String, val title: String, val nativeTitle: String,
    val cover: String, val banner: String, val description: String, val format: String,
    val status: String, val score: String, val episodes: String, val chapters: String,
    val genres: List<String>, val year: String
)

data class AniCharacter(
    val id: Int, val name: String, val nativeName: String, val image: String,
    val role: String, val description: String, val gender: String, val age: String
)

data class AniRelation(val id: Int, val type: String, val title: String, val cover: String, val relation: String)

object AniListClient {
    private const val ENDPOINT = "https://graphql.anilist.co"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS).build()

    private const val MEDIA_FIELDS = """
        id type title { romaji english native } coverImage { large extraLarge } bannerImage
        description(asHtml: false) format status averageScore episodes chapters genres startDate { year }
    """

    suspend fun discover(type: String, sort: String = "TRENDING_DESC", page: Int = 1): List<AniMedia> {
        val query = """
            query($type: MediaType!, $sort: [MediaSort], $page: Int!) {
              Page(page: $page, perPage: 18) {
                media(type: $type, sort: $sort, isAdult: false) { $MEDIA_FIELDS }
              }
            }
        """.trimIndent()
        val vars = JSONObject().put("type", type).put("sort", JSONArray().put(sort)).put("page", page)
        return request(query, vars) { root ->
            val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
            (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toMedia() }
        }
    }

    suspend fun search(type: String?, queryText: String, page: Int = 1): List<AniMedia> {
        if (queryText.isBlank()) return emptyList()
        val typeDeclaration = if (type == null) "" else ", $type: MediaType!"
        val typeArgument = if (type == null) "" else "type: $type,"
        val query = """
            query($search: String!, $page: Int!$typeDeclaration) {
              Page(page: $page, perPage: 24) {
                media(search: $search, $typeArgument isAdult: false, sort: [SEARCH_MATCH]) { $MEDIA_FIELDS }
              }
            }
        """.trimIndent()
        val vars = JSONObject().put("search", queryText).put("page", page)
        if (type != null) vars.put("type", type)
        return request(query, vars) { root ->
            val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
            (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.toMedia() }
        }
    }

    suspend fun media(id: Int): Pair<AniMedia?, Pair<List<AniCharacter>, List<AniRelation>>> {
        val query = """
            query($id: Int!) {
              Media(id: $id) {
                $MEDIA_FIELDS
                characters(sort: [ROLE, RELEVANCE], perPage: 20) {
                  edges { role node { id name { full native } image { large } description(asHtml: false) gender age } }
                }
                relations {
                  edges { relationType node { id type title { romaji english } coverImage { large } } }
                }
              }
            }
        """.trimIndent()
        return request(query, JSONObject().put("id", id)) { root ->
            val media = root.optJSONObject("data")?.optJSONObject("Media")
            val chars = mutableListOf<AniCharacter>()
            val edges = media?.optJSONObject("characters")?.optJSONArray("edges") ?: JSONArray()
            for (i in 0 until edges.length()) {
                val edge = edges.optJSONObject(i) ?: continue
                val node = edge.optJSONObject("node") ?: continue
                val name = node.optJSONObject("name")
                chars += AniCharacter(
                    node.optInt("id"), name?.optString("full").orEmpty(), name?.optString("native").orEmpty(),
                    node.optJSONObject("image")?.optString("large").orEmpty(), edge.optString("role"),
                    node.optString("description"), node.optString("gender"), node.optString("age")
                )
            }
            val relations = mutableListOf<AniRelation>()
            val relationEdges = media?.optJSONObject("relations")?.optJSONArray("edges") ?: JSONArray()
            for (i in 0 until relationEdges.length()) {
                val edge = relationEdges.optJSONObject(i) ?: continue
                val node = edge.optJSONObject("node") ?: continue
                val title = node.optJSONObject("title")
                relations += AniRelation(
                    node.optInt("id"), node.optString("type"),
                    title?.optString("english").takeUnless { it.isNullOrBlank() } ?: title?.optString("romaji").orEmpty(),
                    node.optJSONObject("coverImage")?.optString("large").orEmpty(),
                    edge.optString("relationType").replace('_', ' ').lowercase()
                )
            }
            media?.toMedia() to (chars to relations)
        }
    }

    private suspend fun <T> request(query: String, variables: JSONObject, parse: (JSONObject) -> T): T =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().put("query", query).put("variables", variables)
            val body = payload.toString().toRequestBody(jsonType)
            val request = Request.Builder().url(ENDPOINT).post(body)
                .header("Accept", "application/json").header("User-Agent", "Ryko-Android/1.0").build()
            http.newCall(request).execute().use { response ->
                if (response.code == 429) throw IllegalStateException("AniList is busy. Please wait a moment and try again.")
                if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
                val result = JSONObject(response.body?.string().orEmpty())
                if (result.has("errors")) {
                    val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                    throw IllegalStateException(message ?: "AniList returned an error.")
                }
                parse(result)
            }
        }

    private fun JSONObject.toMedia(): AniMedia {
        val title = optJSONObject("title")
        val cover = optJSONObject("coverImage")
        val scoreValue = optInt("averageScore")
        return AniMedia(
            optInt("id"), optString("type", "ANIME"),
            title?.optString("english").takeUnless { it.isNullOrBlank() } ?: title?.optString("romaji").orEmpty(),
            title?.optString("native").orEmpty(),
            cover?.optString("extraLarge").takeUnless { it.isNullOrBlank() } ?: cover?.optString("large").orEmpty(),
            optString("bannerImage"), optString("description"), optString("format").replace('_', ' '),
            optString("status").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() },
            if (scoreValue > 0) "$scoreValue%" else "—",
            optInt("episodes").takeIf { it > 0 }?.toString() ?: "—",
            optInt("chapters").takeIf { it > 0 }?.toString() ?: "—",
            optJSONArray("genres").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) } },
            optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 }?.toString() ?: "—"
        )
    }
}
