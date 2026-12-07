package com.ryko.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryko.app.ui.components.RykoConnectedButtonGroup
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

private data class FeedForumThread(
    val id: Int,
    val title: String,
    val body: String,
    val user: String,
    val replies: Int,
    val url: String,
)

private object FeedForumRepository {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun latest(): List<FeedForumThread> = withContext(Dispatchers.IO) {
        val query = """
            query {
              Page(page: 1, perPage: 30) {
                threads(sort: [REPLIED_AT_DESC]) {
                  id title body replyCount siteUrl
                  user { name }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().put("query", query).toString()
            .toRequestBody(jsonType)
        val request = Request.Builder()
            .url("https://graphql.anilist.co")
            .post(payload)
            .header("Accept", "application/json")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("AniList forum returned HTTP ${response.code}.")
            val root = JSONObject(response.body?.string().orEmpty())
            val errors = root.optJSONArray("errors")
            if (errors != null && errors.length() > 0) {
                error(errors.optJSONObject(0)?.optString("message") ?: "Could not load forum.")
            }
            val rows = root.optJSONObject("data")?.optJSONObject("Page")
                ?.optJSONArray("threads") ?: return@withContext emptyList()
            buildList {
                for (index in 0 until rows.length()) {
                    val row = rows.optJSONObject(index) ?: continue
                    val user = row.optJSONObject("user")?.optString("name").orEmpty()
                    add(
                        FeedForumThread(
                            id = row.optInt("id"),
                            title = row.optString("title").ifBlank { "Untitled discussion" },
                            body = row.optString("body"),
                            user = user,
                            replies = row.optInt("replyCount"),
                            url = row.optString("siteUrl"),
                        )
                    )
                }
            }
        }
    }
}

@Composable
fun FeedScreen(onMediaClick: (String, String) -> Unit) {
    var section by rememberSaveable { mutableStateOf("Forum") }
    var threads by remember { mutableStateOf<List<FeedForumThread>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val context = LocalContext.current

    LaunchedEffect(section, refresh) {
        if (section != "Forum") return@LaunchedEffect
        loading = true
        error = null
        try {
            threads = FeedForumRepository.latest()
        } catch (e: Exception) {
            error = e.message ?: "Unable to load AniList discussions."
        } finally {
            loading = false
        }
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Feed", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
            if (section == "Forum") {
                IconButton(onClick = { refresh++ }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh forum")
                }
            }
        }
        RykoConnectedButtonGroup(
            options = listOf("Forum", "Video"),
            selected = section,
            onSelect = { section = it },
            modifier = Modifier.fillMaxWidth(),
        )
        if (section == "Video") {
            Box(Modifier.weight(1f)) {
                VideoScreen(onMediaClick = onMediaClick)
            }
        } else {
            when {
                loading && threads.isEmpty() -> RykoLoadingState("Loading discussions", Modifier.weight(1f))
                error != null && threads.isEmpty() -> RykoEmptyState(
                    "Forum unavailable", error.orEmpty(), Modifier.weight(1f)
                ) {
                    Button(onClick = { refresh++ }) { Text("Retry") }
                }
                threads.isEmpty() -> RykoEmptyState(
                    "No discussions yet", "AniList has not returned any public forum threads.", Modifier.weight(1f)
                )
                else -> LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(threads, key = { it.id }) { thread ->
                        Card(
                            onClick = {
                                if (thread.url.isNotBlank()) {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(thread.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                if (thread.body.isNotBlank()) {
                                    Text(
                                        thread.body.replace(Regex("<[^>]*>"), "").take(220),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        thread.user.ifBlank { "AniList user" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        "${thread.replies} replies",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        if (thread.url.isNotBlank()) {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(thread.url)))
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(0.dp),
                                ) { Text("Open discussion") }
                            }
                        }
                    }
                }
            }
        }
    }
}
