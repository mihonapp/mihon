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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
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
private data class RykoNewsArticle(val title: String, val url: String, val summary: String, val date: String, val source: String, val category: String, val feedUrl: String)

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
                            result.add(RykoNewsArticle(title, link, cleanSummary, date, provider.name, provider.category, provider.url))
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
    var legalArticle by remember { mutableStateOf<RykoNewsArticle?>(null) }
    var reportArticle by remember { mutableStateOf<RykoNewsArticle?>(null) }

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
                }, { legalArticle = visible.first() })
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
                RykoNewsRow(article, article.url in bookmarks, { openRykoArticle(context, article.url) }, { toggleRykoBookmark(context, bookmarks, article.url) }, { legalArticle = article })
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

    legalArticle?.let { article ->
        RykoNewsLegalSheet(article = article, onDismiss = { legalArticle = null }, onReport = {
            legalArticle = null
            reportArticle = article
        })
    }
    reportArticle?.let { article ->
        RykoNewsReportDialog(article = article, onDismiss = { reportArticle = null }, onSend = { reason, details ->
            openRykoReportEmail(context, article, reason, details)
            reportArticle = null
        })
    }
}

@Composable
private fun RykoFeaturedNewsCard(article: RykoNewsArticle, saved: Boolean, onOpen: () -> Unit, onSave: () -> Unit, onLegal: () -> Unit) {
    Card(onClick = onOpen, shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Column {
            Box(Modifier.fillMaxWidth().height(150.dp).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer))), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Surface(modifier = Modifier.align(Alignment.TopEnd).padding(10.dp), shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
                    IconButton(onClick = onLegal, modifier = Modifier.size(38.dp)) { Text("!", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.semantics { contentDescription = "Content and legal information" }) }
                }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(article.category.uppercase(), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                Text(article.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (article.summary.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("PUBLISHER-PROVIDED EXCERPT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                    Text(article.summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(article.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(onClick = onSave) { Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, contentDescription = "Bookmark") }
                }
            }
        }
    }
}

@Composable
private fun RykoNewsRow(article: RykoNewsArticle, saved: Boolean, onOpen: () -> Unit, onSave: () -> Unit, onLegal: () -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClick = onOpen), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(article.category, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text(article.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Text(article.source + " · " + article.date.ifBlank { "Latest" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onLegal) { Text("!", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.semantics { contentDescription = "Content and legal information" }) }
                IconButton(onClick = onSave) { Icon(if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, contentDescription = "Save article") }
                IconButton(onClick = onOpen) { Icon(Icons.Filled.OpenInNew, contentDescription = "Open publisher") }
            }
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


@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RykoNewsLegalSheet(
    article: RykoNewsArticle,
    onDismiss: () -> Unit,
    onReport: () -> Unit,
) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("About this news story", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Text(article.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("CONTENT SOURCE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("Publisher: ${article.source}")
            Text("Category: ${article.category}")
            Text("Publication date: ${article.date.ifBlank { "Not supplied by feed" }}")
            Text("Feed address: ${article.feedUrl}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("CONTENT CRITERIA", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("This story was discovered through the publisher feed configured in Ryko. The headline and source details are taken from that feed. Any excerpt shown on the card is publisher-provided and is not represented as an independently written Ryko summary.")
            Text("COPYRIGHT & LEGAL APPROACH", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("Third-party articles, images, logos and other creative materials remain the property of their respective owners. Attribution and a source link do not by themselves grant permission to reproduce copyrighted material. Feed availability is not a reuse licence. Ryko has not yet recorded a provider-specific reuse-permission review for this feed. This notice does not guarantee that every use is authorised.")
            Text("RELEVANT INDIAN LAW", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("The Copyright Act, 1957, including Section 52, contains limited exceptions such as fair dealing for reporting current events. Whether an exception applies depends on the actual use and circumstances; it is not blanket permission to republish feed content. The Information Technology (Intermediary Guidelines and Digital Media Ethics Code) Rules, 2021 define a news aggregator by its role in determining, aggregating, curating and presenting news. Whether particular obligations apply to Ryko depends on how the service operates. This is general information, not legal advice.")
            Text("DATA & REPORT PRIVACY", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("Saved-story bookmarks are stored locally on this device in app preferences. If you choose to report a story, Ryko opens your email app with a prefilled message; no report is sent automatically by Ryko. You must review and send it. Your email app and email provider handle the message under their own privacy practices. Loading publisher feeds also makes network requests to those providers.")
            Text("CREDIT & ORIGINAL REPORTING", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("Originally published by ${article.source}. Open the original publisher page for the complete article, context, corrections and updates.")
            OutlinedButton(
                onClick = { openRykoArticle(context, article.url) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.OpenInNew, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Open original article")
            }
            Button(onClick = onReport, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Flag, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Report a concern")
            }
            Text(
                "This notice describes Ryko's content-handling approach. It is not legal advice or a declaration that every item has been legally approved.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RykoNewsReportDialog(
    article: RykoNewsArticle,
    onDismiss: () -> Unit,
    onSend: (String, String) -> Unit,
) {
    val reasons = listOf(
        "Copyright or permission concern",
        "Missing or incorrect credit",
        "Incorrect or outdated information",
        "Image or artwork concern",
        "Other",
    )
    var selectedReason by remember { mutableStateOf(reasons.first()) }
    var details by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report this story") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose the reason for your report.")
                reasons.forEach { reason ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = selectedReason == reason, onClick = { selectedReason = reason })
                        Text(reason, modifier = Modifier.clickable { selectedReason = reason })
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Additional details (optional)") },
                    minLines = 2,
                    maxLines = 4,
                )
                Text(
                    "Your email app will open with the report addressed to rykocollection@gmail.com. You must review and send it yourself.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSend(selectedReason, details) }) { Text("Continue to email") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun openRykoReportEmail(context: Context, article: RykoNewsArticle, reason: String, details: String) {
    val subject = Uri.encode("Ryko News report: ${article.title}")
    val body = Uri.encode(
        "Hello Ryko team,\n\nI would like to report a concern about this news story.\n\n" +
            "Reason: $reason\n" +
            "Title: ${article.title}\n" +
            "Publisher: ${article.source}\n" +
            "Article URL: ${article.url}\n\n" +
            "Additional details: ${details.ifBlank { "Not provided" }}\n\n" +
            "Thank you."
    )
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:rykocollection@gmail.com?subject=$subject&body=$body"))
    runCatching { context.startActivity(Intent.createChooser(intent, "Send report")) }
}

