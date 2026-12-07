package com.ryko.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryko.app.data.anilist.AniListTokenStore
import com.ryko.app.ui.components.RykoEmptyState
import com.ryko.app.ui.components.RykoLoadingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private data class SocialFollowing(
    val userId: Int,
    val name: String,
    val avatar: String,
    val status: String,
    val score: Double,
    val progress: Int,
    val notes: String,
)

private data class SocialReview(
    val id: Int,
    val name: String,
    val summary: String,
    val body: String,
    val score: Int,
)

private data class SocialDiscussion(
    val id: Int,
    val title: String,
    val body: String,
    val name: String,
    val replies: Int,
    val url: String,
)

private data class MediaSocialData(
    val following: List<SocialFollowing>,
    val reviews: List<SocialReview>,
    val discussions: List<SocialDiscussion>,
)

private object MediaSocialRepository {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun load(mediaId: Int, token: String?): MediaSocialData = withContext(Dispatchers.IO) {
        val query = """
            query MediaSocialPreview {
              Page(page: 1, perPage: 5) {
                mediaList(mediaId: $mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().put("query", query).toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            val root = runCatching { JSONObject(responseText) }.getOrElse {
                error("AniList returned an unreadable response (HTTP ${response.code}).")
            }
            val graphErrors = root.optJSONArray("errors")
            if (!response.isSuccessful || (graphErrors != null && graphErrors.length() > 0)) {
                val messages = buildList {
                    if (graphErrors != null) for (i in 0 until graphErrors.length()) {
                        graphErrors.optJSONObject(i)?.optString("message")
                            ?.takeIf { it.isNotBlank() }?.let(::add)
                    }
                }
                error(messages.joinToString("\n").ifBlank { "AniList Social returned HTTP ${response.code}." })
            }
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: error("AniList did not return Social data.")

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId: Int!) {
              Page(page: 1, perPage: 5) {
                mediaList(mediaId: $mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId: Int!) {
              Page(page: 1, perPage: 5) {
                mediaList(mediaId: $mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId: Int!) {
              Page(page: 1, perPage: 5) {
                mediaList(mediaId: $mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId: Int!) {
              Page(page: 1, perPage: 5) {
                mediaList(mediaId: $mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId: Int!) {
              Page(page: 1, perPage: 5) {
                mediaList(mediaId: $mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId: Int!) {
              Page(page: 1, perPage: 5) {
                mediaList(mediaId: $mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId: Int!) {
              Page(page: 1, perPage: 5) {
                mediaList(mediaId: $mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
 }mediaId: Int!) {
              Page(page: 1, perPage: 5) {
                mediaList(mediaId: $mediaId, isFollowing: true, sort: [UPDATED_TIME_DESC]) {
                  status score progress notes
                  user { id name avatar { large medium } }
                }
                reviews(mediaId: $mediaId, sort: [RATING_DESC]) {
                  id summary bodyRaw: body(asHtml: false) score
                  user { name avatar { medium } }
                }
                threads(mediaCategoryId: $mediaId, sort: [REPLIED_AT_DESC]) {
                  id title bodyRaw: body(asHtml: false) replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject()
            .put("query", query)
            .put("variables", JSONObject().put("mediaId", mediaId))
            .toString().toRequestBody(jsonType)
        val builder = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("AniList Social returned HTTP ${response.code}.")
            val root = JSONObject(responseText)
            val page = root.optJSONObject("data")?.optJSONObject("Page")
                ?: throw IllegalStateException(
                    root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                        ?: "AniList did not return Social data."
                )

            fun JSONArrayRows(name: String) = page.optJSONArray(name) ?: org.json.JSONArray()
            val followingRows = JSONArrayRows("mediaList")
            val following = (0 until followingRows.length()).mapNotNull { index ->
                val row = followingRows.optJSONObject(index) ?: return@mapNotNull null
                val user = row.optJSONObject("user") ?: return@mapNotNull null
                SocialFollowing(
                    userId = user.optInt("id"),
                    name = user.optString("name"),
                    avatar = user.optJSONObject("avatar")?.optString("large")
                        ?.takeIf { it.isNotBlank() }
                        ?: user.optJSONObject("avatar")?.optString("medium").orEmpty(),
                    status = row.optString("status").replace('_', ' ').lowercase()
                        .replaceFirstChar { it.uppercase() },
                    score = row.optDouble("score"),
                    progress = row.optInt("progress"),
                    notes = row.optString("notes"),
                )
            }
            val reviewRows = JSONArrayRows("reviews")
            val reviews = (0 until reviewRows.length()).mapNotNull { index ->
                val row = reviewRows.optJSONObject(index) ?: return@mapNotNull null
                SocialReview(
                    id = row.optInt("id"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    summary = row.optString("summary"),
                    body = row.optString("bodyRaw"),
                    score = row.optInt("score"),
                )
            }
            val threadRows = JSONArrayRows("threads")
            val discussions = (0 until threadRows.length()).mapNotNull { index ->
                val row = threadRows.optJSONObject(index) ?: return@mapNotNull null
                SocialDiscussion(
                    id = row.optInt("id"),
                    title = row.optString("title"),
                    body = row.optString("bodyRaw"),
                    name = row.optJSONObject("user")?.optString("name").orEmpty(),
                    replies = row.optInt("replyCount"),
                    url = row.optString("siteUrl"),
                )
            }
            MediaSocialData(following, reviews, discussions)
        }
    }
}

@Composable
fun MediaSocialPreview(mediaId: Int) {
    val context = LocalContext.current
    var data by remember(mediaId) { mutableStateOf<MediaSocialData?>(null) }
    var loading by remember(mediaId) { mutableStateOf(true) }
    var error by remember(mediaId) { mutableStateOf<String?>(null) }

    LaunchedEffect(mediaId) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            data = MediaSocialRepository.load(mediaId, token)
        } catch (e: Exception) {
            error = e.message ?: "Could not load title Social."
        } finally {
            loading = false
        }
    }

    if (loading && data == null) {
        RykoLoadingState("Loading title Social")
        return
    }
    if (error != null && data == null) {
        RykoEmptyState("Social unavailable", error.orEmpty())
        return
    }

    val social = data ?: return
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.following.isEmpty()) {
                Text("No followed users have this title in their list yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(social.following, key = { it.userId }) { entry ->
                        Card(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://anilist.co/user/${Uri.encode(entry.name)}")
                                    ))
                                }
                            },
                            modifier = Modifier.width(220.dp),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (entry.avatar.isNotBlank()) {
                                    AsyncImage(
                                        model = entry.avatar,
                                        contentDescription = null,
                                        modifier = Modifier.size(42.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(entry.status, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("Progress: ${entry.progress} · Score: ${entry.score}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (entry.notes.isNotBlank()) {
                                Text(entry.notes, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reviews", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.reviews.isEmpty()) {
                Text("No reviews have been posted for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.reviews.forEach { review ->
                    Card(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://anilist.co/review/${review.id}")
                                ))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(review.name.ifBlank { "AniList user" }, fontWeight = FontWeight.SemiBold)
                                Text("Score ${review.score}/100", color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            if (review.summary.isNotBlank()) {
                                Text(review.summary, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                review.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Discussions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (social.discussions.isEmpty()) {
                Text("No discussions have been started for this title yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                social.discussions.forEach { thread ->
                    Card(
                        onClick = {
                            if (thread.url.isNotBlank()) runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer
                        ),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(thread.title, fontWeight = FontWeight.Bold)
                            Text(
                                thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(thread.name, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium)
                                Text("${thread.replies} replies", color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}
