package com.ryko.app.ui.social

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryko.app.data.anilist.AniListTokenStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Ryko-owned AniList social data layer. It deliberately has no AniSync imports or session objects. */
private object RykoSocialApi {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(22, TimeUnit.SECONDS)
        .callTimeout(28, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun graph(query: String, variables: JSONObject = JSONObject(), token: String? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().put("query", query).put("variables", variables)
                .toString().toRequestBody(jsonType)
            val builder = Request.Builder().url("https://graphql.anilist.co")
                .post(payload).header("Accept", "application/json")
            if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
            http.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) error("AniList returned HTTP ${response.code}.")
                val root = JSONObject(raw)
                val errors = root.optJSONArray("errors")
                if (errors != null && errors.length() > 0) {
                    error(errors.optJSONObject(0)?.optString("message") ?: "AniList request failed.")
                }
                root.optJSONObject("data") ?: JSONObject()
            }
        }

    suspend fun forumThreads(mediaId: Int? = null, search: String = ""): List<SocialThread> {
        val query = """
            query(${'$'}page: Int, ${'$'}perPage: Int, ${'$'}mediaId: Int, ${'$'}search: String) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo { currentPage hasNextPage }
                threads(mediaId: ${'$'}mediaId, search: ${'$'}search, sort: [REPLIED_AT_DESC]) {
                  id title body replyCount viewCount isLocked siteUrl
                  user { name avatar { large } }
                  categories { id name }
                  media { id title { userPreferred } coverImage { large } }
                }
              }
            }
        """.trimIndent()
        val vars = JSONObject().put("page", 1).put("perPage", 30)
        if (mediaId != null) vars.put("mediaId", mediaId)
        if (search.isNotBlank()) vars.put("search", search)
        val page = graph(query, vars).optJSONObject("Page") ?: return emptyList()
        return page.optJSONArray("threads").toSocialThreads()
    }

    suspend fun feedActivities(): List<SocialActivity> {
        val query = """
            query {
              Page(page: 1, perPage: 30) {
                activities(sort: [ID_DESC], type: TEXT) {
                  ... on TextActivity { id text likeCount isLiked createdAt user { name avatar { large } } }
                }
              }
            }
        """.trimIndent()
        val page = graph(query).optJSONObject("Page") ?: return emptyList()
        val rows = page.optJSONArray("activities") ?: JSONArray()
        return buildList {
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val user = row.optJSONObject("user")
                add(SocialActivity(row.optInt("id"), user?.optString("name").orEmpty(),
                    row.optString("text"), row.optInt("likeCount"), row.optBoolean("isLiked")))
            }
        }
    }

    suspend fun thread(threadId: Int): SocialThreadDetail {
        val query = """
            query(${'$'}id: Int) {
              Thread(id: ${'$'}id) {
                id title body replyCount viewCount isLocked isLiked likeCount siteUrl
                user { name }
                comments {
                  id comment likeCount isLiked
                  user { name }
                  childComments { id comment likeCount isLiked user { name } }
                }
              }
            }
        """.trimIndent()
        val row = graph(query, JSONObject().put("id", threadId)).optJSONObject("Thread")
            ?: error("This discussion is unavailable.")
        val comments = row.optJSONArray("comments") ?: JSONArray()
        val parsed = buildList {
            for (i in 0 until comments.length()) {
                val item = comments.optJSONObject(i) ?: continue
                val user = item.optJSONObject("user")?.optString("name").orEmpty()
                add(SocialComment(item.optInt("id"), user, item.optString("comment"),
                    item.optInt("likeCount"), item.optBoolean("isLiked")))
                val children = item.optJSONArray("childComments") ?: JSONArray()
                for (j in 0 until children.length()) {
                    val child = children.optJSONObject(j) ?: continue
                    add(SocialComment(child.optInt("id"),
                        child.optJSONObject("user")?.optString("name").orEmpty(),
                        "↳ " + child.optString("comment"), child.optInt("likeCount"),
                        child.optBoolean("isLiked")))
                }
            }
        }
        return SocialThreadDetail(row.optInt("id"), row.optString("title"),
            row.optString("body"), row.optJSONObject("user")?.optString("name").orEmpty(),
            row.optInt("replyCount"), row.optInt("likeCount"), row.optBoolean("isLiked"), parsed)
    }

    suspend fun createThread(title: String, body: String, mediaId: Int? = null, token: String) {
        val mutation = """
            mutation(${'$'}title: String, ${'$'}body: String, ${'$'}mediaId: Int) {
              CreateThread(title: ${'$'}title, body: ${'$'}body, mediaId: ${'$'}mediaId) { id }
            }
        """.trimIndent()
        val vars = JSONObject().put("title", title).put("body", body)
        if (mediaId != null && mediaId > 0) vars.put("mediaId", mediaId)
        graph(mutation, vars, token)
    }

    suspend fun addComment(threadId: Int, comment: String, token: String) {
        val mutation = """
            mutation(${'$'}threadId: Int, ${'$'}comment: String) {
              SaveThreadComment(threadId: ${'$'}threadId, comment: ${'$'}comment) { id }
            }
        """.trimIndent()
        graph(mutation, JSONObject().put("threadId", threadId).put("comment", comment), token)
    }

    suspend fun likeThread(threadId: Int, token: String) {
        graph("mutation(${'$'}id: Int) { ToggleLikeV2(id: ${'$'}id, type: THREAD) }",
            JSONObject().put("id", threadId), token)
    }
}

private data class SocialThread(
    val id: Int, val title: String, val body: String, val user: String,
    val replies: Int, val mediaTitle: String = "", val categories: String = ""
)
private data class SocialActivity(val id: Int, val user: String, val text: String, val likes: Int, val liked: Boolean)
private data class SocialComment(val id: Int, val user: String, val text: String, val likes: Int, val liked: Boolean)
private data class SocialThreadDetail(
    val id: Int, val title: String, val body: String, val user: String,
    val replies: Int, val likes: Int, val liked: Boolean, val comments: List<SocialComment>
)

private fun JSONArray?.toSocialThreads(): List<SocialThread> {
    val rows = this ?: return emptyList()
    return buildList {
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val categories = row.optJSONArray("categories") ?: JSONArray()
            val media = row.optJSONObject("media")?.optJSONObject("title")?.optString("userPreferred").orEmpty()
            add(SocialThread(row.optInt("id"), row.optString("title"), row.optString("body"),
                row.optJSONObject("user")?.optString("name").orEmpty(), row.optInt("replyCount"),
                media, (0 until categories.length()).mapNotNull { categories.optJSONObject(it)?.optString("name") }.joinToString(" · ")))
        }
    }
}

@Composable
fun RykoFeedForumScreen(
    initialTab: Int = 0,
    onThreadClick: (Int) -> Unit,
    onConnectAniList: () -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(initialTab.coerceIn(0, 1)) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selected) {
            listOf("Feed", "Forum").forEachIndexed { index, title ->
                Tab(selected = selected == index, onClick = { selected = index }, text = { Text(title) })
            }
        }
        if (selected == 0) RykoActivityFeed(onConnectAniList)
        else RykoForumList(onThreadClick = onThreadClick, onConnectAniList = onConnectAniList)
    }
}

@Composable
private fun RykoActivityFeed(onConnectAniList: () -> Unit) {
    var rows by remember { mutableStateOf<List<SocialActivity>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        loading = true
        runCatching { RykoSocialApi.feedActivities() }
            .onSuccess { rows = it }.onFailure { error = it.message }
        loading = false
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Activity feed", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        when {
            loading -> CircularProgressIndicator()
            error != null -> SocialError(error ?: "Could not load feed.", onConnectAniList)
            rows.isEmpty() -> Text("No public text activities are available right now.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(rows, key = { it.id }) { activity ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(activity.user, fontWeight = FontWeight.Bold)
                            Text(activity.text, maxLines = 8, overflow = TextOverflow.Ellipsis)
                            Text("♥ ${activity.likes}", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RykoForumList(onThreadClick: (Int) -> Unit, onConnectAniList: () -> Unit, mediaId: Int? = null) {
    var rows by remember { mutableStateOf<List<SocialThread>>(emptyList()) }
    var search by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(search, mediaId, refresh) {
        loading = true
        error = null
        runCatching { RykoSocialApi.forumThreads(mediaId, search) }
            .onSuccess { rows = it }.onFailure { error = it.message }
        loading = false
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
            label = { Text("Search discussions") }, singleLine = true)
        when {
            loading && rows.isEmpty() -> CircularProgressIndicator()
            error != null && rows.isEmpty() -> SocialError(error ?: "Could not load forum.", onConnectAniList) { refresh++ }
            rows.isEmpty() -> Text("No discussions found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(rows, key = { it.id }) { thread ->
                    Card(onClick = { onThreadClick(thread.id) }, modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(thread.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (thread.body.isNotBlank()) Text(thread.body.replace(Regex("<[^>]*>"), "").take(240),
                                maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (thread.mediaTitle.isNotBlank()) Text(thread.mediaTitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            Text("${thread.user.ifBlank { "AniList user" }}  ·  ${thread.replies} replies",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (thread.categories.isNotBlank()) Text(thread.categories, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RykoForumMediaScreen(mediaId: Int, mediaTitle: String, onBack: () -> Unit, onThreadClick: (Int) -> Unit, onCreateThread: () -> Unit, onConnectAniList: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack) { Text("Back") }
            Button(onClick = onCreateThread) { Text("New thread") }
        }
        Text(mediaTitle, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        RykoForumList(onThreadClick, onConnectAniList, mediaId)
    }
}

@Composable
fun RykoForumThreadScreen(threadId: Int, onBack: () -> Unit, onConnectAniList: () -> Unit) {
    val context = LocalContext.current
    var detail by remember(threadId) { mutableStateOf<SocialThreadDetail?>(null) }
    var loading by remember(threadId) { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var comment by rememberSaveable(threadId) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(threadId, refresh) {
        loading = true
        runCatching { RykoSocialApi.thread(threadId) }
            .onSuccess { detail = it }.onFailure { error = it.message }
        loading = false
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = onBack) { Text("← Back") }
        when {
            loading -> CircularProgressIndicator()
            detail == null -> SocialError(error ?: "Discussion unavailable.", onConnectAniList) { refresh++ }
            else -> {
                val thread = detail!!
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Text(thread.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("by ${thread.user} · ${thread.replies} replies · ♥ ${thread.likes}",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(thread.body.replace(Regex("<[^>]*>"), ""), style = MaterialTheme.typography.bodyLarge)
                    }
                    item { Text("Comments", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
                    items(thread.comments, key = { it.id }) { item ->
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(item.user, fontWeight = FontWeight.Bold)
                                Text(item.text.replace(Regex("<[^>]*>"), ""))
                                Text("♥ ${item.likes}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(comment, { comment = it }, Modifier.weight(1f), placeholder = { Text("Write a comment") })
                    Button(enabled = comment.isNotBlank() && !sending, onClick = {
                        sending = true
                    }) { Text(if (sending) "…" else "Send") }
                }
                LaunchedEffect(sending) {
                    if (sending) {
                        val token = withContext(Dispatchers.IO) { AniListTokenStore.read(context) }
                        if (token.isNullOrBlank()) { sending = false; onConnectAniList() }
                        else {
                            runCatching { RykoSocialApi.addComment(threadId, comment.trim(), token) }
                                .onSuccess { comment = ""; refresh++ }
                                .onFailure { error = it.message }
                            sending = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RykoForumCreateScreen(mediaId: Int, onBack: () -> Unit, onCreated: () -> Unit, onConnectAniList: () -> Unit) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onBack) { Text("← Back") }
        Text("Create discussion", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
        OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth().weight(1f), label = { Text("Write your post") })
        if (error != null) Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
        Button(enabled = title.isNotBlank() && body.isNotBlank() && !sending, onClick = { sending = true }) {
            Text(if (sending) "Publishing…" else "Publish discussion")
        }
    }
    LaunchedEffect(sending) {
        if (sending) {
            val token = withContext(Dispatchers.IO) { AniListTokenStore.read(context) }
            if (token.isNullOrBlank()) { sending = false; onConnectAniList() }
            else {
                runCatching { RykoSocialApi.createThread(title.trim(), body.trim(), mediaId.takeIf { it > 0 }, token) }
                    .onSuccess { onCreated() }.onFailure { error = it.message }
                sending = false
            }
        }
    }
}

@Composable
private fun SocialError(message: String, onConnectAniList: () -> Unit, onRetry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(message, color = MaterialTheme.colorScheme.error)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onRetry != null) TextButton(onClick = onRetry) { Text("Retry") }
            TextButton(onClick = onConnectAniList) { Text("Connect AniList") }
        }
    }
}
