package com.ryko.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ryko.app.data.anilist.AniListTokenStore
import com.ryko.app.ui.components.RykoEmptyState
import com.ryko.app.ui.components.RykoLoadingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private data class ForumComment(val id: Int, val text: String, val user: String, val likes: Int)

private object ForumThreadRepository {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private suspend fun request(query: String, token: String?): JSONObject = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url("https://graphql.anilist.co")
            .post(JSONObject().put("query", query).toString().toRequestBody(jsonType))
            .header("Accept", "application/json")
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        http.newCall(builder.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val root = JSONObject(body)
            if (!response.isSuccessful || root.has("errors")) {
                val message = root.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                error(message?.takeIf { it.isNotBlank() } ?: "AniList request failed (HTTP ${response.code}).")
            }
            root.optJSONObject("data") ?: error("AniList returned no data.")
        }
    }

    suspend fun load(id: Int, token: String?): Pair<JSONObject, List<ForumComment>> {
        val query = """
            query {
              Thread(id: $id) {
                id title body replyCount likeCount isLiked isSubscribed isLocked siteUrl
                user { name avatar { medium } }
              }
              Page(page: 1, perPage: 30) {
                threadComments(threadId: $id, sort: [ID]) {
                  id comment likeCount
                  user { name }
                }
              }
            }
        """.trimIndent()
        val data = request(query, token)
        val thread = data.optJSONObject("Thread") ?: error("This discussion could not be found.")
        val rows = data.optJSONObject("Page")?.optJSONArray("threadComments")
        val comments = buildList {
            if (rows != null) for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                add(ForumComment(row.optInt("id"), row.optString("comment"),
                    row.optJSONObject("user")?.optString("name").orEmpty(), row.optInt("likeCount")))
            }
        }
        return thread to comments
    }

    suspend fun comment(id: Int, text: String, token: String) {
        val escaped = JSONObject.quote(text)
        val query = """mutation { SaveThreadComment(threadId: $id, comment: $escaped) { id } }"""
        request(query, token)
    }
}

@Composable
fun ForumThreadScreen(threadId: Int, onBack: () -> Unit, onUserClick: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var thread by remember(threadId) { mutableStateOf<JSONObject?>(null) }
    var comments by remember(threadId) { mutableStateOf<List<ForumComment>>(emptyList()) }
    var loading by remember(threadId) { mutableStateOf(true) }
    var error by remember(threadId) { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var actionMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(threadId, refresh) {
        loading = true
        error = null
        try {
            val token = AniListTokenStore.read(context)
            val result = ForumThreadRepository.load(threadId, token)
            thread = result.first
            comments = result.second
        } catch (e: Exception) {
            error = e.message ?: "Could not load this discussion."
        } finally { loading = false }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack) { Text("Back") }
            TextButton(onClick = { refresh++ }) { Text("Refresh") }
        }
        if (loading && thread == null) {
            RykoLoadingState("Loading discussion", Modifier.weight(1f))
        } else if (error != null && thread == null) {
            RykoEmptyState("Discussion unavailable", error.orEmpty(), Modifier.weight(1f)) {
                Button(onClick = { refresh++ }) { Text("Retry") }
            }
        } else {
            val current = thread
            if (current != null) {
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(current.optString("title"), style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold)
                            val author = current.optJSONObject("user")?.optString("name").orEmpty()
                            Text("By $author",
                                modifier = Modifier.clickable { if (author.isNotBlank()) onUserClick(author) },
                                color = MaterialTheme.colorScheme.primary)
                            Card(shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                                Text(current.optString("body").replace(Regex("<[^>]*>"), ""),
                                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                            }
                            Text("${current.optInt("replyCount")} replies · ${current.optInt("likeCount")} likes",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Comments", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                    items(comments, key = { it.id }) { item ->
                        Card(shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(item.user.ifBlank { "AniList user" },
                                    modifier = Modifier.clickable { if (item.user.isNotBlank()) onUserClick(item.user) },
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary)
                                Text(item.text.replace(Regex("<[^>]*>"), ""))
                                Text("${item.likes} likes", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (comments.isEmpty()) item { Text("No comments yet. Start the conversation.") }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (actionMessage != null) Text(actionMessage!!, color = MaterialTheme.colorScheme.error)
                    OutlinedTextField(value = draft, onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Write a comment") },
                        enabled = !sending && !current.optBoolean("isLocked"))
                    Button(
                        onClick = {
                            scope.launch {
                                sending = true
                                actionMessage = null
                                try {
                                    val token = AniListTokenStore.read(context)
                                        ?: error("Connect your AniList account to comment.")
                                    ForumThreadRepository.comment(threadId, draft.trim(), token)
                                    draft = ""
                                    refresh++
                                } catch (e: Exception) {
                                    actionMessage = e.message ?: "Could not post comment."
                                } finally { sending = false }
                            }
                        },
                        enabled = draft.isNotBlank() && !sending && !current.optBoolean("isLocked"),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (sending) "Posting…" else "Post comment") }
                }
            }
        }
    }
}
