package com.ryko.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Xml
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL

private data class RykoNewsProvider(val name: String, val url: String, val category: String)
private data class RykoNewsArticle(val title: String, val url: String, val summary: String, val date: String, val source: String, val category: String)

private val rykoNewsProviders = listOf(
    RykoNewsProvider("Anime News Network", "https://www.animenewsnetwork.com/news/rss.xml?ann-edition=us", "Anime"),
    RykoNewsProvider("Crunchyroll News", "https://cr-news-api-service.prd.crunchyrollsvc.com/v1/en-US/rss", "Anime"),
    RykoNewsProvider("Anime Corner", "https://animecorner.me/feed/", "Anime"),
    RykoNewsProvider("MyAnimeList", "https://myanimelist.net/rss/news.xml", "Anime"),
    RykoNewsProvider("Manga Mogura", "https://mangamogura.com/feed/", "Manga"),
)

private suspend fun fetchRykoNews(): List<RykoNewsArticle> = withContext(Dispatchers.IO) {
    rykoNewsProviders.flatMap { provider ->
        runCatching { parseRykoFeed(provider) }.getOrDefault(emptyList())
    }.distinctBy { it.url.ifBlank { it.title } }.sortedByDescending { it.date }
}

private fun parseRykoFeed(provider: RykoNewsProvider): List<RykoNewsArticle> {
    val connection = URL(provider.url).openConnection() as HttpURLConnection
    connection.connectTimeout = 8000
    connection.readTimeout = 8000
    connection.setRequestProperty("User-Agent", "RykoAndroid/1.0 RSS reader")
    return try {
        connection.inputStream.use { stream ->
            val parser = Xml.newPullParser()
            parser.setInput(stream, null)
            val result = mutableListOf<RykoNewsArticle>()
            var inEntry = false
            var title = ""
            var link = ""
            var summary = ""
            var date = ""
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    val tag = parser.name.lowercase()
                    if (tag == "item" || tag == "entry") {
                        inEntry = true
                        title = ""
                        link = ""
                        summary = ""
                        date = ""
                    } else if (inEntry) {
                        when (tag) {
                            "title" -> title = parser.nextText().trim()
                            "link" -> {
                                val href = parser.getAttributeValue(null, "href")
                                link = if (href != null) href else parser.nextText().trim()
                            }
                            "description", "summary", "content", "encoded" -> if (summary.isBlank()) summary = parser.nextText().trim()
                            "pubdate", "published", "updated" -> date = parser.nextText().trim()
                        }
                    }
                } else if (event == XmlPullParser.END_TAG) {
                    val tag = parser.name.lowercase()
                    if (tag == "item" || tag == "entry") {
                        if (title.isNotBlank() && link.startsWith("http")) {
                            val cleanSummary = summary.replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").take(240)
                            result.add(RykoNewsArticle(title, link, cleanSummary, date, provider.name, provider.category))
                        }
                        inEntry = false
                    }
                }
                event = parser.next()
            }
            result
        }
    } finally {
        connection.disconnect()
    }
}

@Composable
fun NewsScreen() {
    val context = LocalContext.current
    val articles = remember { mutableStateListOf<RykoNewsArticle>() }
    val bookmarks = remember { mutableStateListOf<String>() }
    var category by remember { mutableStateOf("For You") }
    var query by remember { mutableStateOf("") }
    var savedOnly by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("Connecting to news publishers…") }

    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("ryko_news", Context.MODE_PRIVATE)
        bookmarks.addAll(prefs.getStringSet("bookmarks", emptySet()).orEmpty())
    }
    LaunchedEffect(refreshKey) {
        loading = true
        status = "Refreshing publisher feeds…"
        val fresh = fetchRykoNews()
        articles.clear()
        articles.addAll(fresh)
        loading = false
        status = if (fresh.isEmpty()) "No publisher feeds responded. Try refreshing." else "Loaded " + fresh.size + " stories from " + fresh.map { it.source }.distinct().size + " publishers"
    }

    val categories = listOf("For You", "Anime", "Manga", "Manhwa", "Industry", "Movies", "Games")
    val visible = articles.filter { article ->
        val categoryOk = category == "For You" || article.category.equals(category, true) || (category == "Manhwa" && article.category == "Manga") || (category == "Industry" && article.source == "Anime News Network")
        val queryOk = article.title.contains(query, true) || article.summary.contains(query, true)
        categoryOk && queryOk && (!savedOnly || article.url in bookmarks)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("News", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                    Text("Anime & Manga Updates", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row {
                    IconButton(onClick = { savedOnly = !savedOnly }) {
                        Icon(if (savedOnly) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, contentDescription = "Saved articles")
                    }
                    IconButton(onClick = { refreshKey++ }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                }
            }
        }
        item {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, contentDescription = null)
                    Spacer(Modifier.width(10.dp))
                    Box {
                        if (query.isEmpty()) Text("Search anime and manga news…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        BasicTextField(value = query, onValueChange = { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface))
                    }
                }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { name ->
                    FilterChip(selected = category == name, onClick = { category = name; savedOnly = false }, label = { Text(name) })
                }
            }
        }
        if (!savedOnly && visible.isNotEmpty()) {
            item {
                Text("Featured Story", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                RykoFeaturedNewsCard(visible.first(), visible.first().url in bookmarks, {
                    openRykoArticle(context, visible.first().url)
                }, {
                    toggleRykoBookmark(context, bookmarks, visible.first().url)
                })
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (savedOnly) "Saved Articles" else "Latest News", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
        if (visible.isEmpty() && !loading) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Text(if (savedOnly) "No saved articles yet." else "No stories found. " + status, Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            items(visible.drop(if (!savedOnly && visible.isNotEmpty()) 1 else 0), key = { it.url }) { article ->
                RykoNewsRow(article, article.url in bookmarks, { openRykoArticle(context, article.url) }, { toggleRykoBookmark(context, bookmarks, article.url) })
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.TrendingUp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Trending", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text("Trending ranking will use article recency and engagement signals in a later update.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        item {
            Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Providers: " + rykoNewsProviders.joinToString { it.name }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RykoFeaturedNewsCard(article: RykoNewsArticle, saved: Boolean, onOpen: () -> Unit, onSave: () -> Unit) {
    Card(onClick = onOpen, shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Column {
            Box(Modifier.fillMaxWidth().height(150.dp).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer))), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(article.category.uppercase(), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(article.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (article.summary.isNotBlank()) Text(article.summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(article.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(onClick = onSave) { Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, contentDescription = "Bookmark") }
                }
            }
        }
    }
}

@Composable
private fun RykoNewsRow(article: RykoNewsArticle, saved: Boolean, onOpen: () -> Unit, onSave: () -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClick = onOpen), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(article.category, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text(article.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(article.source + " · " + article.date.ifBlank { "Latest" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onSave) { Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, contentDescription = "Save article") }
            IconButton(onClick = onOpen) { Icon(Icons.Filled.OpenInNew, contentDescription = "Open publisher") }
        }
    }
}

private fun toggleRykoBookmark(context: Context, bookmarks: MutableList<String>, url: String) {
    if (url in bookmarks) bookmarks.remove(url) else bookmarks.add(url)
    context.getSharedPreferences("ryko_news", Context.MODE_PRIVATE).edit().putStringSet("bookmarks", bookmarks.toSet()).apply()
}

private fun openRykoArticle(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
