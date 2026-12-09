package com.ryko.app.data.social

import android.content.Context
import android.text.format.DateUtils
import com.ryko.app.data.anilist.AniListTokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AniListSocialFeedPage(val activities: List<AniListSocialActivity>, val hasNextPage: Boolean)

data class AniListSocialActivity(
    val id: Int, val activityType: String, val author: String, val avatarUrl: String,
    val body: String, val status: String, val progress: String, val mediaTitle: String,
    val mediaType: String, val coverUrl: String, val createdAt: Long, val likeCount: Int,
    val replyCount: Int, val isLiked: Boolean, val isSubscribed: Boolean,
    val isLocked: Boolean, val isPinned: Boolean, val siteUrl: String,
) {
    val timestamp: String
        get() = DateUtils.getRelativeTimeSpanString(
            createdAt * 1000L, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
        ).toString()
}

/** Direct Ryko -> AniList GraphQL feed client; no AniSync social runtime. */
object AniListSocialFeedRepository {
    private const val ENDPOINT = "https://graphql.anilist.co"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS).build()

    suspend fun loadFeed(context: Context, page: Int = 1, following: Boolean = false, filter: String = "All"): AniListSocialFeedPage =
        withContext(Dispatchers.IO) {
            val token = AniListTokenStore.read(context)
            if (following && token.isNullOrBlank()) {
                throw IllegalStateException("Connect your AniList account to view the Following feed.")
            }
            val followingArgument = if (following) "isFollowing: true," else ""
            val globalArgument = if (following) "" else "hasRepliesOrTypeText: true,"
            val typeIn = when (filter) {
                "Status" -> "TEXT"
                "Anime" -> "ANIME_LIST"
                "Manga" -> "MANGA_LIST"
                else -> "TEXT, ANIME_LIST, MANGA_LIST"
            }
            val query = """
                query (§page: Int!) {
                  Page(page: §page, perPage: 25) {
                    activities($followingArgument $globalArgument type_in: [$typeIn] sort: ID_DESC) {
                      __typename
                      ... on TextActivity {
                        id text type replyCount likeCount isLiked isSubscribed isLocked isPinned createdAt siteUrl
                        user { name avatar { large } }
                      }
                      ... on ListActivity {
                        id status progress type replyCount likeCount isLiked isSubscribed isLocked isPinned createdAt siteUrl
                        user { name avatar { large } }
                        media { type title { userPreferred } coverImage { large } }
                      }
                    }
                    pageInfo { hasNextPage }
                  }
                }
            """.trimIndent().replace("§", 36.toChar().toString())
            val payload = JSONObject().put("query", query)
                .put("variables", JSONObject().put("page", page))
                .toString().toRequestBody(jsonType)
            val request = Request.Builder().url(ENDPOINT).post(payload)
                .header("Accept", "application/json")
                .apply { if (!token.isNullOrBlank()) header("Authorization", "Bearer $token") }
                .header("User-Agent", "Ryko-Android/1.0").build()

            http.newCall(request).execute().use { apiResponse ->
                val raw = apiResponse.body?.string().orEmpty()
                if (!apiResponse.isSuccessful) {
                    throw IllegalStateException(
                        when (apiResponse.code) {
                            429 -> "AniList is receiving too many requests. Please try again shortly."
                            401, 403 -> "AniList authorization expired. Please reconnect your account."
                            else -> "AniList feed request failed (${apiResponse.code})."
                        }
                    )
                }
                val root = JSONObject(raw)
                val errors = root.optJSONArray("errors")
                if (errors != null && errors.length() > 0) {
                    val message = errors.optJSONObject(0)?.optString("message")
                    throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "AniList could not load this feed.")
                }
                val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("activities")
                    ?: return@withContext AniListSocialFeedPage(emptyList(), false)
                val activities = buildList {
                    for (index in 0 until rows.length()) {
                        val row = rows.optJSONObject(index) ?: continue
                        val user = row.optJSONObject("user") ?: continue
                        val media = row.optJSONObject("media")
                        val mediaType = media?.optString("type").orEmpty()
                        val title = media?.optJSONObject("title")?.optString("userPreferred").orEmpty()
                        val body = row.optString("text").takeIf { it.isNotBlank() } ?: buildString {
                            val state = row.optString("status").replace('_', ' ').lowercase()
                            if (state.isNotBlank()) append(state.replaceFirstChar { it.uppercase() })
                            val progress = row.optString("progress")
                            if (progress.isNotBlank() && progress != "null") {
                                if (isNotEmpty()) append(" · ")
                                append(progress)
                            }
                        }
                        add(AniListSocialActivity(
                            id = row.optInt("id"), activityType = row.optString("__typename"),
                            author = user.optString("name", "AniList user"),
                            avatarUrl = user.optJSONObject("avatar")?.optString("large").orEmpty(),
                            body = body, status = row.optString("status"), progress = row.optString("progress"),
                            mediaTitle = title, mediaType = mediaType,
                            coverUrl = media?.optJSONObject("coverImage")?.optString("large").orEmpty(),
                            createdAt = row.optLong("createdAt"), likeCount = row.optInt("likeCount"),
                            replyCount = row.optInt("replyCount"), isLiked = row.optBoolean("isLiked"),
                            isSubscribed = row.optBoolean("isSubscribed"), isLocked = row.optBoolean("isLocked"),
                            isPinned = row.optBoolean("isPinned"), siteUrl = row.optString("siteUrl")
                        ))
                    }
                }
                val hasNextPage = root.optJSONObject("data")?.optJSONObject("Page")
                    ?.optJSONObject("pageInfo")?.optBoolean("hasNextPage") ?: false
                AniListSocialFeedPage(activities, hasNextPage)
            }
        }
    
    suspend fun toggleActivityLike(context: Context, activityId: Int): Unit =
        withContext(Dispatchers.IO) {
            val token = AniListTokenStore.read(context)
                ?: throw IllegalStateException("Connect your AniList account before liking activities.")
            val mutation = """
                mutation (§id: Int!) {
                  ToggleLikeV2(id: §id, type: ACTIVITY) { __typename }
                }
            """.trimIndent().replace("§", 36.toChar().toString())
            val payload = JSONObject().put("query", mutation)
                .put("variables", JSONObject().put("id", activityId))
                .toString().toRequestBody(jsonType)
            val request = Request.Builder().url(ENDPOINT).post(payload)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + token)
                .header("User-Agent", "Ryko-Android/1.0").build()
            http.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("AniList like request failed (§{response.code}).")
                val root = JSONObject(raw)
                val errors = root.optJSONArray("errors")
                if (errors != null && errors.length() > 0) {
                    throw IllegalStateException(errors.optJSONObject(0)?.optString("message") ?: "AniList could not update this like.")
                }
                if (root.optJSONObject("data")?.isNull("ToggleLikeV2") == true) {
                    throw IllegalStateException("AniList did not confirm the like update.")
                }
            }
        }

    suspend fun toggleActivitySubscription(context: Context, activityId: Int, subscribe: Boolean): Unit =
        withContext(Dispatchers.IO) {
            val token = AniListTokenStore.read(context)
                ?: throw IllegalStateException("Connect your AniList account before subscribing to activities.")
            val mutation = """
                mutation (§activityId: Int!, §subscribe: Boolean!) {
                  ToggleActivitySubscription(activityId: §activityId, subscribe: §subscribe) { __typename }
                }
            """.trimIndent().replace("§", 36.toChar().toString())
            val payload = JSONObject().put("query", mutation)
                .put("variables", JSONObject().put("activityId", activityId).put("subscribe", subscribe))
                .toString().toRequestBody(jsonType)
            val request = Request.Builder().url(ENDPOINT).post(payload)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + token)
                .header("User-Agent", "Ryko-Android/1.0").build()
            http.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("AniList subscription request failed (§{response.code}).")
                val root = JSONObject(raw)
                val errors = root.optJSONArray("errors")
                if (errors != null && errors.length() > 0) {
                    throw IllegalStateException(errors.optJSONObject(0)?.optString("message") ?: "AniList could not update this subscription.")
                }
                if (root.optJSONObject("data")?.isNull("ToggleActivitySubscription") == true) {
                    throw IllegalStateException("AniList did not confirm the subscription update.")
                }
            }
        }

}