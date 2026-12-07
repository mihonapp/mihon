package com.ryko.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ryko.app.data.anilist.AniListAccountApi
import com.ryko.app.data.anilist.AniListSyncRepository
import com.ryko.app.data.anilist.AniListTokenStore
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val profileTabs = listOf("Overview", "Anime", "Manga", "Statistics", "Activity", "Social", "Favorites", "Reviews")

@Composable
fun ProfileScreen(onSettingsClick: () -> Unit = {}, onAniListConnect: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authConnected by AniListTokenStore.connected.collectAsState()
    var connected by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var syncing by remember { mutableStateOf(false) }
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(authConnected) {
        val token = AniListTokenStore.read(context)
        connected = !token.isNullOrBlank()
        if (connected) {
            loading = true
            error = null
            runCatching { AniListAccountApi.profile(token!!) }
                .onSuccess { profile = it }
                .onFailure {
                    error = it.message ?: "Unable to load your AniList profile."
                    if (error.orEmpty().contains("expired", true) || error.orEmpty().contains("sign in again", true)) {
                        AniListTokenStore.clear(context)
                        connected = false
                        profile = null
                    }
                }
            loading = false
        } else profile = null
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ProfileAccountHeader(
                profile, connected, loading, error, message, onSettingsClick, onAniListConnect,
                syncing = syncing,
                onSync = {
                    scope.launch {
                        val token = AniListTokenStore.read(context)
                        if (token.isNullOrBlank()) {
                            connected = false
                            onAniListConnect()
                        } else {
                            syncing = true
                            message = null
                            runCatching {
                                val viewer = AniListAccountApi.viewer(token)
                                AniListSyncRepository(context).sync(token, viewer.id)
                                AniListAccountApi.profile(token)
                            }.onSuccess {
                                profile = it
                                message = "AniList profile and library refreshed."
                            }.onFailure { error = it.message ?: "AniList sync failed." }
                            syncing = false
                        }
                    }
                }
            )
        }
        if (profile != null) {
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    profileTabs.forEachIndexed { index, label ->
                        FilterChip(selected = selectedTab == index, onClick = { selectedTab = index }, label = { Text(label) })
                    }
                }
            }
            item {
                when (selectedTab) {
                    0 -> OverviewSection(profile!!)
                    1 -> MediaStatisticsSection("Anime statistics", profile!!.optJSONObject("statistics")?.optJSONObject("anime"), true)
                    2 -> MediaStatisticsSection("Manga statistics", profile!!.optJSONObject("statistics")?.optJSONObject("manga"), false)
                    3 -> AllStatisticsSection(profile!!)
                    4 -> ActivitySection(profile!!)
                    5 -> SocialSection(profile!!)
                    6 -> FavoritesSection(profile!!)
                    else -> ReviewsSection(profile!!)
                }
            }
        } else if (!loading && !connected) {
            item {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Connect your AniList account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Your real profile, lists, statistics, favourites, activity and reviews will appear here.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = onAniListConnect) { Text("Connect AniList") }
                    }
                }
            }
        }
        if (loading) item {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}

@Composable
private fun ProfileAccountHeader(
    profile: JSONObject?, connected: Boolean, loading: Boolean, error: String?, message: String?,
    onSettings: () -> Unit, onConnect: () -> Unit, syncing: Boolean, onSync: () -> Unit
) {
    val context = LocalContext.current
    val name = profile?.optString("name").orEmpty()
    val avatar = profile?.optJSONObject("avatar")?.optString("large").orEmpty()
    val banner = profile?.optString("bannerImage").orEmpty()
    val about = profile?.optString("about").orEmpty()
    val siteUrl = profile?.optString("siteUrl").orEmpty()
    val joined = profile?.optLong("createdAt") ?: 0L
    Column {
        Box(Modifier.fillMaxWidth().height(174.dp).background(
            Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.surfaceVariant))
        )) {
            if (banner.isNotBlank()) AsyncImage(banner, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            IconButton(onClick = onSettings, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings")
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (avatar.isNotBlank()) AsyncImage(avatar, name, Modifier.size(76.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            else Box(Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text(name.take(1).uppercase().ifBlank { "?" }, style = MaterialTheme.typography.headlineLarge)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name.ifBlank { if (loading) "Loading AniList…" else "AniList account" },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (profile != null) {
                    Text("AniList user #${profile.optInt("id")}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    if (joined > 0) Text(
                        "Member since " + SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(Date(joined * 1000)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else Text(if (connected) "Connected" else "Not connected", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (about.isNotBlank()) Text(about, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!connected) TextButton(onClick = onConnect) { Text("Connect AniList") }
            else {
                TextButton(onClick = onSync, enabled = !syncing && !loading) { Text(if (syncing) "Syncing…" else "Sync account") }
                if (siteUrl.isNotBlank()) TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(siteUrl))) }
                }) { Text("Open AniList") }
            }
            Spacer(Modifier.weight(1f))
            Text(profile?.optInt("unreadNotificationCount")?.let { "Notifications: $it" }.orEmpty(),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        error?.let { Text(it, Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        message?.let { Text(it, Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun OverviewSection(profile: JSONObject) {
    val anime = profile.optJSONObject("statistics")?.optJSONObject("anime")
    val manga = profile.optJSONObject("statistics")?.optJSONObject("manga")
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading("Your AniList overview", "Live account statistics")
        StatGrid(listOf(
            "Anime entries" to (anime?.optInt("count") ?: 0).toString(),
            "Manga entries" to (manga?.optInt("count") ?: 0).toString(),
            "Episodes watched" to (anime?.optInt("episodesWatched") ?: 0).toString(),
            "Watch time" to ((anime?.optInt("minutesWatched") ?: 0) / 60).toString() + " hours",
            "Chapters read" to (manga?.optInt("chaptersRead") ?: 0).toString(),
            "Volumes read" to (manga?.optInt("volumesRead") ?: 0).toString(),
            "Anime mean score" to formatScore(anime?.optDouble("meanScore") ?: 0.0),
            "Manga mean score" to formatScore(manga?.optDouble("meanScore") ?: 0.0)
        ))
        SectionHeading("Top anime genres", null)
        JsonRankedList(anime?.optJSONArray("genres"), "genre", "count")
        SectionHeading("Top manga genres", null)
        JsonRankedList(manga?.optJSONArray("genres"), "genre", "count")
    }
}

@Composable
private fun MediaStatisticsSection(title: String, data: JSONObject?, anime: Boolean) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading(title, "Values loaded from AniList")
        if (data == null) Text("AniList has not returned these statistics.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            val metrics = if (anime) listOf(
                "Entries" to data.optInt("count").toString(),
                "Episodes watched" to data.optInt("episodesWatched").toString(),
                "Minutes watched" to data.optInt("minutesWatched").toString(),
                "Mean score" to formatScore(data.optDouble("meanScore")),
                "Score deviation" to formatScore(data.optDouble("standardDeviation"))
            ) else listOf(
                "Entries" to data.optInt("count").toString(),
                "Chapters read" to data.optInt("chaptersRead").toString(),
                "Volumes read" to data.optInt("volumesRead").toString(),
                "Mean score" to formatScore(data.optDouble("meanScore")),
                "Score deviation" to formatScore(data.optDouble("standardDeviation"))
            )
            StatGrid(metrics)
            SectionHeading("Status distribution", null)
            JsonRankedList(data.optJSONArray("statuses"), "status", "count")
            SectionHeading("Genres", null)
            JsonRankedList(data.optJSONArray("genres"), "genre", "count")
            SectionHeading("Formats", null)
            JsonRankedList(data.optJSONArray("formats"), "format", "count")
            SectionHeading("Title lengths", null)
            JsonRankedList(data.optJSONArray("lengths"), "length", "count")
            SectionHeading("Release years", null)
            JsonRankedList(data.optJSONArray("releaseYears"), "releaseYear", "count")
            SectionHeading("Start years", null)
            JsonRankedList(data.optJSONArray("startYears"), "startYear", "count")
            SectionHeading("Countries", null)
            JsonRankedList(data.optJSONArray("countries"), "country", "count")
            SectionHeading("Score distribution", null)
            JsonRankedList(data.optJSONArray("scores"), "score", "count")
            SectionHeading("Tags", null)
            JsonNestedRankedList(data.optJSONArray("tags"), "tag", "name", "count")
            SectionHeading("Staff", null)
            JsonNestedRankedList(data.optJSONArray("staff"), "staff", "name", "full", "count")
            if (anime) {
                SectionHeading("Studios", null)
                JsonNestedRankedList(data.optJSONArray("studios"), "studio", "name", "count")
                SectionHeading("Voice actors", null)
                JsonNestedRankedList(data.optJSONArray("voiceActors"), "voiceActor", "name", "full", "count")
            }
        }
    }
}

@Composable
private fun AllStatisticsSection(profile: JSONObject) {
    val stats = profile.optJSONObject("statistics")
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SectionHeading("Complete account statistics", "Anime and manga breakdowns from AniList")
        MediaStatisticsSection("Anime", stats?.optJSONObject("anime"), true)
        MediaStatisticsSection("Manga", stats?.optJSONObject("manga"), false)
    }
}

@Composable
private fun ActivitySection(profile: JSONObject) {
    val nodes = profile.optJSONObject("activities")?.optJSONArray("nodes") ?: JSONArray()
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeading("Recent activity", "Latest list activity from AniList")
        if (nodes.length() == 0) Text("No recent list activity was returned.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (i in 0 until nodes.length()) {
            val item = nodes.optJSONObject(i) ?: continue
            val title = item.optJSONObject("media")?.optJSONObject("title")?.optString("userPreferred").orEmpty()
            val status = item.optString("status").replace("_", " ").lowercase()
            val progress = item.optString("progress")
            InfoCard(title.ifBlank { "AniList activity" }, listOf(status, progress).filter { it.isNotBlank() }.joinToString(" • "))
        }
    }
}

@Composable
private fun SocialSection(profile: JSONObject) {
    val followers = profile.optJSONObject("followers")?.optJSONObject("pageInfo")?.optInt("total") ?: 0
    val following = profile.optJSONObject("following")?.optJSONObject("pageInfo")?.optInt("total") ?: 0
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading("Social", "Live AniList account counts")
        StatGrid(listOf("Followers" to followers.toString(), "Following" to following.toString()))
    }
}

@Composable
private fun FavoritesSection(profile: JSONObject) {
    val favourites = profile.optJSONObject("favourites")
    val keys = listOf("anime", "manga", "characters", "staff", "studios")
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading("Favorites", "Your AniList favourite collections")
        StatGrid(keys.map { key ->
            key.replaceFirstChar { it.uppercase() } to
                (favourites?.optJSONObject(key)?.optJSONObject("pageInfo")?.optInt("total") ?: 0).toString()
        })
        SectionHeading("Favourite anime", null)
        JsonFavouriteList(favourites?.optJSONObject("anime")?.optJSONArray("nodes"), "title", "userPreferred")
        SectionHeading("Favourite manga", null)
        JsonFavouriteList(favourites?.optJSONObject("manga")?.optJSONArray("nodes"), "title", "userPreferred")
        SectionHeading("Favourite characters", null)
        JsonFavouriteList(favourites?.optJSONObject("characters")?.optJSONArray("nodes"), "name", "full")
        SectionHeading("Favourite staff", null)
        JsonFavouriteList(favourites?.optJSONObject("staff")?.optJSONArray("nodes"), "name", "full")
        SectionHeading("Favourite studios", null)
        JsonFavouriteList(favourites?.optJSONObject("studios")?.optJSONArray("nodes"), "name", null)
    }
}

@Composable
private fun ReviewsSection(profile: JSONObject) {
    val nodes = profile.optJSONObject("reviews")?.optJSONArray("nodes") ?: JSONArray()
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeading("Published reviews", "Your latest AniList reviews")
        if (nodes.length() == 0) Text("No published reviews were returned.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (i in 0 until nodes.length()) {
            val item = nodes.optJSONObject(i) ?: continue
            val title = item.optJSONObject("media")?.optJSONObject("title")?.optString("userPreferred").orEmpty()
            val summary = item.optString("summary")
            InfoCard(title.ifBlank { "AniList review" }, "Score: " + formatScore(item.optDouble("score")) + " • " + summary.take(180))
        }
    }
}

@Composable
private fun StatGrid(values: List<Pair<String, String>>) {
    values.chunked(2).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            row.forEach { (label, value) ->
                Card(Modifier.weight(1f), shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun JsonRankedList(array: JSONArray?, nameKey: String, countKey: String) {
    if (array == null || array.length() == 0) {
        Text("No statistics available.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            InfoCard(item.optString(nameKey).replace("_", " ").ifBlank { "Other" }, item.optInt(countKey).toString())
        }
    }
}

@Composable
private fun JsonNestedRankedList(array: JSONArray?, parent: String, child: String, count: String) =
    JsonNestedRankedList(array, parent, child, null, count)

@Composable
private fun JsonNestedRankedList(array: JSONArray?, parent: String, child: String, grandchild: String?, count: String) {
    if (array == null || array.length() == 0) {
        Text("No statistics available.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val nested = item.optJSONObject(parent)
            val value = if (grandchild == null) nested?.optString(child).orEmpty()
                else nested?.optJSONObject(child)?.optString(grandchild).orEmpty()
            InfoCard(value.ifBlank { "Other" }, item.optInt(count).toString())
        }
    }
}

@Composable
private fun JsonFavouriteList(array: JSONArray?, parent: String, child: String?) {
    if (array == null || array.length() == 0) {
        Text("No favourites in this collection.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val nested = item.optJSONObject(parent)
            val name = if (child == null) item.optString(parent)
                else nested?.optString(child).orEmpty()
            InfoCard(name.ifBlank { "AniList favourite" }, "AniList ID: " + item.optInt("id"))
        }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InfoCard(title: String, detail: String) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun formatScore(value: Double): String =
    if (value.isNaN() || value <= 0.0) "—" else String.format(Locale.getDefault(), "%.1f", value)
