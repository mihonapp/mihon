package com.ryko.app.data.anilist

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * Builds a personalised trailer ranking from the signed-in AniList account.
 * The catalogue itself remains public; only the ranking and seen-title filter
 * depend on the user's account.
 */
object AniListVideoFeedRepository {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun personalized(context: Context): List<AniMedia> = withContext(Dispatchers.IO) {
        val token = AniListTokenStore.read(context)
            ?: throw IllegalStateException("Connect your AniList account to build your personal trailer feed.")
        val viewer = AniListAccountApi.viewer(token)
        val genreCounts = loadGenreTaste(token)
        val savedIds = mutableSetOf<Int>()

        // Read several list pages so titles already in the user's library do not
        // dominate the recommendation feed. A bounded scan avoids a long login wait.
        for (page in 1..6) {
            val entries = AniListAccountApi.listPage(token, viewer.id, "ANIME", page)
            savedIds += entries.map { it.mediaId }
            if (entries.size < 50) break
        }

        val candidates = buildList {
            for (page in 1..4) {
                addAll(AniListClient.discover("ANIME", "POPULARITY_DESC", page))
            }
        }.asSequence()
            .filter { !it.trailerUrl.isNullOrBlank() }
            .filterNot { it.id in savedIds }
            .distinctBy { it.id }
            .toList()

        candidates.sortedByDescending { media -> relevanceScore(media, genreCounts) }
    }

    private suspend fun loadGenreTaste(token: String): Map<String, Int> = withContext(Dispatchers.IO) {
        val query = """
            query {
              Viewer {
                statistics {
                  anime {
                    genres { genre count }
                  }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().put("query", query).toString().toRequestBody(jsonType)
        val request = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $token")
            .header("User-Agent", "Ryko-Android/1.0")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("AniList profile request failed (${response.code}).")
            }
            val root = JSONObject(response.body?.string().orEmpty())
            val errors = root.optJSONArray("errors")
            if (errors != null && errors.length() > 0) {
                throw IllegalStateException(
                    errors.optJSONObject(0)?.optString("message")
                        ?: "Could not read your AniList anime preferences."
                )
            }
            val rows = root.optJSONObject("data")
                ?.optJSONObject("Viewer")
                ?.optJSONObject("statistics")
                ?.optJSONObject("anime")
                ?.optJSONArray("genres")
            buildMap {
                if (rows != null) {
                    for (index in 0 until rows.length()) {
                        val row = rows.optJSONObject(index) ?: continue
                        val genre = row.optString("genre").trim()
                        val count = row.optInt("count")
                        if (genre.isNotBlank() && count > 0) put(genre, count)
                    }
                }
            }
        }
    }

    private fun relevanceScore(media: AniMedia, genreCounts: Map<String, Int>): Double {
        val genreScore = media.genres.sumOf { genre ->
            sqrt((genreCounts[genre] ?: 0).toDouble()) * 10.0
        }
        val qualityScore = media.score.removeSuffix("%").toDoubleOrNull()?.div(100.0) ?: 0.0
        val recencyScore = media.year.toIntOrNull()?.let { year ->
            ((year - 2000).coerceIn(0, 26) / 26.0) * 1.5
        } ?: 0.0
        return genreScore + qualityScore + recencyScore
    }
}
