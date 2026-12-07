package com.ryko.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private data class ProfileTab(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val profileTabs = listOf(
    ProfileTab("Overview", Icons.Filled.Home), ProfileTab("Anime", Icons.Filled.Movie),
    ProfileTab("Manga", Icons.Filled.MenuBook), ProfileTab("Statistics", Icons.Filled.BarChart),
    ProfileTab("Activity", Icons.Filled.Timeline), ProfileTab("Social", Icons.Filled.People),
    ProfileTab("Favorites", Icons.Filled.Favorite), ProfileTab("Reviews", Icons.Filled.RateReview),
)

@Composable
fun ProfileScreen(
    onSettingsClick: () -> Unit = {},
    onAniListConnect: () -> Unit = {},
    onMediaClick: (String, Int) -> Unit = { _, _ -> },
) {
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

    suspend fun loadProfile(syncLibrary: Boolean) {
        val token = AniListTokenStore.read(context)
        if (token.isNullOrBlank()) {
            connected = false
            profile = null
            onAniListConnect()
            return
        }
        loading = true
        error = null
        message = null
        try {
            if (syncLibrary) {
                val viewer = AniListAccountApi.viewer(token)
                AniListSyncRepository(context).sync(token, viewer.id)
            }
            profile = AniListAccountApi.profile(token)
            connected = true
            if (syncLibrary) message = "AniList profile and library refreshed."
        } catch (failure: Exception) {
            error = failure.message ?: "Unable to load your AniList profile."
            if (error.orEmpty().contains("expired", true) || error.orEmpty().contains("reconnect", true)) {
                AniListTokenStore.clear(context)
                connected = false
                profile = null
            }
        } finally {
            loading = false
        }
    }

    LaunchedEffect(authConnected) {
        val token = AniListTokenStore.read(context)
        connected = !token.isNullOrBlank()
        if (connected) loadProfile(false) else profile = null
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ProfileAccountHeader(
                profile, connected, loading, syncing, error, message, onSettingsClick, onAniListConnect,
                onSync = {
                    scope.launch {
                        syncing = true
                        loadProfile(true)
                        syncing = false
                    }
                },
                onRetry = { scope.launch { loadProfile(false) } },
            )
        }
        if (profile != null) {
            item {
                ProfileTabButtonGroup(
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it },
                )
            }
            item {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        (fadeIn(tween(220)) + scaleIn(initialScale = 0.985f, animationSpec = tween(220)))
                            .togetherWith(fadeOut(tween(140)))
                    },
                    label = "AniList profile tab transition",
                ) { tab ->
                    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        ProfileTabHero(tab)
                        when (tab) {
                            0 -> OverviewSection(profile!!, onMediaClick)
                            1 -> MediaLibrarySection("Anime library", profile!!, true, onMediaClick)
                            2 -> MediaLibrarySection("Manga library", profile!!, false, onMediaClick)
                            3 -> StatisticsSection(profile!!)
                            4 -> ActivitySection(profile!!, onMediaClick)
                            5 -> SocialSection(profile!!)
                            6 -> FavoritesSection(profile!!, onMediaClick)
                            else -> ReviewsSection(profile!!, onMediaClick)
                        }
                    }
                }
            }
        } else if (!loading && !connected) {
            item {
                EmptyProfileCard(Icons.Filled.Link, "Connect your AniList account",
                    "Your profile, library, statistics, favourites, activity and reviews will appear here.",
                    "Connect AniList", onAniListConnect)
            }
        } else if (!loading && error != null) {
            item {
                EmptyProfileCard(Icons.Filled.CloudOff, "Your profile could not load",
                    error.orEmpty(), "Try again", { scope.launch { loadProfile(false) } })
            }
        }
        if (loading) item {
            Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator()
                Text("Loading your AniList profile…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}


@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileTabButtonGroup(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
) {
    ButtonGroup(
        overflowIndicator = { menuState ->
            ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
        },
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        expandedRatio = 0f,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        profileTabs.forEachIndexed { index, tab ->
            toggleableItem(
                checked = selectedTab == index,
                label = tab.title,
                onCheckedChange = { checked ->
                    if (checked) onTabSelected(index)
                },
                icon = {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                },
            )
        }
    }
}


@Composable
private fun MediaLibraryBanner(stats: JSONObject?, anime: Boolean) {
    val count = stats?.optInt("count") ?: 0
    val progress = stats?.optInt(if (anime) "episodesWatched" else "chaptersRead") ?: 0
    val completed = statusCount(stats, "COMPLETED")
    val mean = stats?.optDouble("meanScore") ?: 0.0
    val accent = if (anime) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer
    Row(
        modifier = Modifier.fillMaxWidth().clip(
            RoundedCornerShape(topStart = 28.dp, topEnd = 8.dp, bottomEnd = 28.dp, bottomStart = 8.dp)
        ).background(Brush.linearGradient(listOf(accent, MaterialTheme.colorScheme.surfaceContainerHigh)))
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(if (anime) "IN YOUR WATCHLIST" else "ON YOUR BOOKSHELF",
                style = MaterialTheme.typography.labelSmall, letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(count.toString(), style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onSurface)
            Text(if (anime) "anime entries" else "manga entries",
                style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(horizontalAlignment = Alignment.End) {
                Text(progress.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(if (anime) "episodes" else "chapters", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(completed, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("completed", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (mean > 0.0) Text("★ ${formatScore(mean)} avg", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun StatisticsComparisonStrip(anime: JSONObject?, manga: JSONObject?) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(Icons.Filled.Movie, null, tint = MaterialTheme.colorScheme.primary)
            Text((anime?.optInt("count") ?: 0).toString(), style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold)
            Text("Anime", style = MaterialTheme.typography.titleMedium)
            Text("${(anime?.optInt("minutesWatched") ?: 0) / 60} hours watched",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.width(1.dp).height(88.dp).background(MaterialTheme.colorScheme.outlineVariant))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Icon(Icons.Filled.MenuBook, null, tint = MaterialTheme.colorScheme.tertiary)
            Text((manga?.optInt("count") ?: 0).toString(), style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold)
            Text("Manga", style = MaterialTheme.typography.titleMedium)
            Text("${manga?.optInt("chaptersRead") ?: 0} chapters read",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SocialCountDisplay(followers: Int, following: Int) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(followers.toString(), style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
            Text("FOLLOWERS", style = MaterialTheme.typography.labelMedium,
                letterSpacing = 1.2.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(following.toString(), style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.tertiary)
            Text("FOLLOWING", style = MaterialTheme.typography.labelMedium,
                letterSpacing = 1.2.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProfileTabHero(tab: Int) {
    val title = profileTabs[tab].title
    val subtitle = when (tab) {
        0 -> "Your anime and manga identity"
        1 -> "Your watchlist, progress and completed series"
        2 -> "Your reading shelf and chapter progress"
        3 -> "Patterns, ratings and collection insights"
        4 -> "A timeline of what you have been watching and reading"
        5 -> "The people connected to your AniList account"
        6 -> "The titles and people you have chosen"
        else -> "Your thoughts and published reviews"
    }
    val accent = when (tab) {
        0 -> MaterialTheme.colorScheme.primaryContainer
        1 -> MaterialTheme.colorScheme.tertiaryContainer
        2 -> MaterialTheme.colorScheme.secondaryContainer
        3 -> MaterialTheme.colorScheme.primaryContainer
        4 -> MaterialTheme.colorScheme.surfaceContainerHigh
        5 -> MaterialTheme.colorScheme.secondaryContainer
        6 -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val heroShape = when (tab) {
        0 -> RoundedCornerShape(topStart = 30.dp, topEnd = 8.dp, bottomEnd = 30.dp, bottomStart = 8.dp)
        1 -> RoundedCornerShape(28.dp, 8.dp, 28.dp, 8.dp)
        2 -> RoundedCornerShape(8.dp, 28.dp, 8.dp, 28.dp)
        3 -> RoundedCornerShape(34.dp)
        4 -> RoundedCornerShape(topStart = 8.dp, topEnd = 28.dp, bottomEnd = 8.dp, bottomStart = 28.dp)
        5 -> RoundedCornerShape(36.dp, 8.dp, 36.dp, 8.dp)
        6 -> RoundedCornerShape(24.dp, 24.dp, 8.dp, 8.dp)
        else -> RoundedCornerShape(8.dp, 24.dp, 24.dp, 8.dp)
    }
    val typography = when (tab) {
        0 -> MaterialTheme.typography.displaySmall
        1, 2 -> MaterialTheme.typography.headlineLarge
        3 -> MaterialTheme.typography.displayMedium
        4 -> MaterialTheme.typography.headlineMedium
        5 -> MaterialTheme.typography.headlineSmall
        6 -> MaterialTheme.typography.displaySmall
        else -> MaterialTheme.typography.headlineLarge
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(heroShape)
            .background(accent)
            .padding(horizontal = 20.dp, vertical = if (tab == 5) 15.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.8.sp,
            )
            Text(
                text = title,
                style = typography,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .size(if (tab == 5) 54.dp else 64.dp)
                .clip(
                    when (tab) {
                        0, 6 -> CircleShape
                        1, 3 -> RoundedCornerShape(22.dp)
                        2, 7 -> RoundedCornerShape(8.dp, 22.dp, 8.dp, 22.dp)
                        else -> RoundedCornerShape(18.dp)
                    }
                )
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = profileTabs[tab].icon,
                contentDescription = null,
                modifier = Modifier.size(30.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ProfileAccountHeader(
    profile: JSONObject?, connected: Boolean, loading: Boolean, syncing: Boolean,
    error: String?, message: String?, onSettings: () -> Unit, onConnect: () -> Unit,
    onSync: () -> Unit, onRetry: () -> Unit,
) {
    val context = LocalContext.current
    val name = profile?.optString("name").orEmpty()
    val avatar = profile?.optJSONObject("avatar")?.optString("large").orEmpty()
    val banner = profile?.optString("bannerImage").orEmpty()
    val about = profile?.optString("about").orEmpty()
    val siteUrl = profile?.optString("siteUrl").orEmpty()
    val joined = profile?.optLong("createdAt") ?: 0L
    val followers = profile?.optJSONObject("followers")?.optJSONObject("pageInfo")?.optInt("total") ?: 0
    val following = profile?.optJSONObject("following")?.optJSONObject("pageInfo")?.optInt("total") ?: 0
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth().height(184.dp).background(Brush.linearGradient(listOf(
            MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.secondaryContainer)))) {
            if (banner.isNotBlank()) {
                AsyncImage(banner, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f)))))
            }
            Text("YOUR ANILIST SPACE", Modifier.align(Alignment.BottomStart).padding(20.dp),
                color = if (banner.isNotBlank()) Color.White else MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            IconButton(onClick = onSettings, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Filled.Settings, "Profile settings",
                    tint = if (banner.isNotBlank()) Color.White else MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box {
                if (avatar.isNotBlank()) AsyncImage(avatar, name, Modifier.size(82.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                else Box(Modifier.size(82.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Text(name.take(1).uppercase().ifBlank { "?" }, style = MaterialTheme.typography.headlineLarge)
                }
                Surface(Modifier.align(Alignment.BottomEnd).size(20.dp), shape = CircleShape,
                    color = if (connected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.background)) {}
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(name.ifBlank { if (loading) "Loading AniList…" else "AniList account" },
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (profile != null) {
                    Text("AniList member #${profile.optInt("id")}", color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelMedium)
                    if (joined > 0) Text("Joined " + SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(Date(joined * 1000)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Text(if (connected) "Connected" else "Not connected", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (about.isNotBlank()) Text(about, Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
        if (profile != null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HeaderCountCard("Followers", followers, Icons.Filled.People, Modifier.weight(1f))
            HeaderCountCard("Following", following, Icons.Filled.PersonAdd, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!connected) FilledTonalButton(onClick = onConnect, shape = MaterialTheme.shapes.large) {
                Icon(Icons.Filled.Link, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Connect AniList")
            } else {
                FilledTonalButton(onClick = onSync, enabled = !syncing && !loading, shape = MaterialTheme.shapes.large) {
                    if (syncing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Filled.Sync, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp)); Text(if (syncing) "Syncing…" else "Sync account")
                }
                if (siteUrl.isNotBlank()) TextButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(siteUrl))) }
                }) { Icon(Icons.Filled.OpenInNew, null, Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("AniList") }
                if (error != null) TextButton(onClick = onRetry) { Text("Retry") }
            }
        }
        if (error != null && profile != null) Text(error, Modifier.padding(horizontal = 18.dp),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        if (message != null) Text(message, Modifier.padding(horizontal = 18.dp),
            color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun HeaderCountCard(label: String, count: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    Card(modifier, shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(count.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun OverviewSection(profile: JSONObject, onMediaClick: (String, Int) -> Unit) {
    val anime = profile.optJSONObject("statistics")?.optJSONObject("anime")
    val manga = profile.optJSONObject("statistics")?.optJSONObject("manga")
    val recent = (jsonObjects(profile.optJSONArray("animeEntries")) + jsonObjects(profile.optJSONArray("mangaEntries")))
        .sortedByDescending { it.optLong("updatedAt") }.take(6)
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SectionHeading("Your journey", "A snapshot of your AniList activity", Icons.Filled.AutoAwesome)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("Anime entries", anime?.optInt("count") ?: 0, Icons.Filled.Movie, Modifier.weight(1f), MaterialTheme.colorScheme.primaryContainer)
            MetricCard("Manga entries", manga?.optInt("count") ?: 0, Icons.Filled.MenuBook, Modifier.weight(1f), MaterialTheme.colorScheme.secondaryContainer)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricCard("Episodes", anime?.optInt("episodesWatched") ?: 0, Icons.Filled.PlayCircle, Modifier.weight(1f), MaterialTheme.colorScheme.tertiaryContainer)
            MetricCard("Chapters", manga?.optInt("chaptersRead") ?: 0, Icons.Filled.AutoStories, Modifier.weight(1f), MaterialTheme.colorScheme.surfaceContainerHigh)
        }
        SectionHeading("Your ratings", "Average scores from your lists", Icons.Filled.Star)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ScoreHighlight("Anime mean", anime?.optDouble("meanScore") ?: 0.0, Modifier.weight(1f))
            ScoreHighlight("Manga mean", manga?.optDouble("meanScore") ?: 0.0, Modifier.weight(1f))
        }
        SectionHeading("Recently updated", "Your latest list entries", Icons.Filled.History)
        if (recent.isEmpty()) ProfileEmptyMessage("No recent library entries were returned.") else MediaPosterRow(recent, onMediaClick)
        SectionHeading("Favourite genres", "Your most common genres", Icons.Filled.LocalFireDepartment)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GenreMiniCard(anime?.optJSONArray("genres"), "Anime", Modifier.weight(1f))
            GenreMiniCard(manga?.optJSONArray("genres"), "Manga", Modifier.weight(1f))
        }
        SectionError(profile, "animeLibrary")
        SectionError(profile, "mangaLibrary")
    }
}

@Composable
private fun MediaLibrarySection(title: String, profile: JSONObject, anime: Boolean, onMediaClick: (String, Int) -> Unit) {
    val stats = profile.optJSONObject("statistics")?.optJSONObject(if (anime) "anime" else "manga")
    val entries = jsonObjects(profile.optJSONArray(if (anime) "animeEntries" else "mangaEntries"))
    var statusFilter by remember(anime) { mutableStateOf("ALL") }
    val statuses = listOf("ALL", "CURRENT", "COMPLETED", "PLANNING", "PAUSED", "DROPPED")
    val filtered = if (statusFilter == "ALL") entries else entries.filter { it.optString("status") == statusFilter }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
        SectionHeading(title, "Your AniList list • latest updated entries", if (anime) Icons.Filled.Movie else Icons.Filled.MenuBook)
        MediaLibraryBanner(stats = stats, anime = anime)
        SectionHeading("Collection status", "Distribution from AniList", Icons.Filled.DonutLarge)
        StatusDonutCard(stats?.optJSONArray("statuses"))
        SectionHeading("Your library", "${entries.size} entries loaded • sorted by last updated", Icons.Filled.ViewList)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            statuses.forEach { status ->
                FilterChip(statusFilter == status, { statusFilter = status },
                    label = { Text(if (status == "ALL") "All" else status.lowercase().replaceFirstChar { it.uppercase() }) })
            }
        }
        if (filtered.isEmpty()) ProfileEmptyMessage(if (entries.isEmpty()) "Your AniList library is empty or has not loaded yet." else "No entries match this status.")
        else filtered.forEach { entry -> MediaListCard(entry, anime, onMediaClick) }
        SectionError(profile, if (anime) "animeLibrary" else "mangaLibrary")
    }
}

@Composable
private fun MediaListCard(entry: JSONObject, anime: Boolean, onMediaClick: (String, Int) -> Unit) {
    val media = entry.optJSONObject("media") ?: JSONObject()
    val title = media.optJSONObject("title")?.optString("userPreferred").orEmpty().ifBlank { "Untitled entry" }
    val cover = media.optJSONObject("coverImage")?.optString("large").orEmpty()
    val status = entry.optString("status").lowercase().replace("_", " ").replaceFirstChar { it.uppercase() }
    val progress = entry.optInt("progress")
    val total = media.optInt(if (anime) "episodes" else "chapters")
    Card(onClick = { onMediaClick(if (anime) "ANIME" else "MANGA", media.optInt("id")) },
        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cover.isNotBlank()) AsyncImage(cover, title, Modifier.width(62.dp).height(88.dp).clip(RoundedCornerShape(13.dp)), contentScale = ContentScale.Crop)
            else Box(Modifier.width(62.dp).height(88.dp).clip(RoundedCornerShape(13.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
                Icon(if (anime) Icons.Filled.Movie else Icons.Filled.MenuBook, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(if (anime) "Episode $progress${if (total > 0) " / $total" else ""}" else "Chapter $progress${if (total > 0) " / $total" else ""}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (total > 0) LinearProgressIndicator(progress = (progress.toFloat() / total).coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
            }
            if (entry.optDouble("score") > 0.0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Star, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                Text(formatScore(entry.optDouble("score")), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MediaPosterRow(entries: List<JSONObject>, onMediaClick: (String, Int) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 4.dp)) {
        items(entries) { entry ->
            val media = entry.optJSONObject("media") ?: JSONObject()
            val cover = media.optJSONObject("coverImage")?.optString("large").orEmpty()
            val title = media.optJSONObject("title")?.optString("userPreferred").orEmpty()
            val type = media.optString("type")
            Card(onClick = { onMediaClick(type, media.optInt("id")) }, modifier = Modifier.width(112.dp),
                shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (cover.isNotBlank()) AsyncImage(cover, title, Modifier.fillMaxWidth().height(145.dp), contentScale = ContentScale.Crop)
                    else Box(Modifier.fillMaxWidth().height(145.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh))
                    Text(title, Modifier.padding(horizontal = 8.dp).padding(bottom = 8.dp),
                        style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun StatisticsSection(profile: JSONObject) {
    val stats = profile.optJSONObject("statistics")
    val anime = stats?.optJSONObject("anime")
    val manga = stats?.optJSONObject("manga")
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        SectionHeading("Your statistics", "A deeper look at your anime and manga history", Icons.Filled.Insights)
        StatisticsComparisonStrip(anime = anime, manga = manga)
        SectionHeading("Anime status", null, Icons.Filled.DonutLarge); StatusDonutCard(anime?.optJSONArray("statuses"))
        SectionHeading("Manga status", null, Icons.Filled.DonutLarge); StatusDonutCard(manga?.optJSONArray("statuses"))
        SectionHeading("Anime score distribution", "Your scored anime entries", Icons.Filled.BarChart); ScoreDistributionCard(anime?.optJSONArray("scores"))
        SectionHeading("Manga score distribution", "Your scored manga entries", Icons.Filled.BarChart); ScoreDistributionCard(manga?.optJSONArray("scores"))
        SectionHeading("Top anime genres", "Ranked by AniList entry count", Icons.Filled.LocalFireDepartment); RankedBarsCard(anime?.optJSONArray("genres"), "genre", "count")
        SectionHeading("Top manga genres", "Ranked by AniList entry count", Icons.Filled.LocalFireDepartment); RankedBarsCard(manga?.optJSONArray("genres"), "genre", "count")
        SectionHeading("Formats", null, Icons.Filled.CalendarMonth)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RankedTextCard("Anime formats", anime?.optJSONArray("formats"), "format", "count", Modifier.weight(1f))
            RankedTextCard("Manga formats", manga?.optJSONArray("formats"), "format", "count", Modifier.weight(1f))
        }
        SectionError(profile, "animeLibrary"); SectionError(profile, "mangaLibrary")
    }
}

@Composable
private fun StatusDonutCard(array: JSONArray?) {
    val rows = jsonObjects(array).filter { it.optInt("count") > 0 }
    val total = rows.sumOf { it.optInt("count") }
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.outline)
    ExpressiveCard {
        if (rows.isEmpty() || total <= 0) ProfileEmptyMessage("AniList has not returned status statistics.")
        else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    var start = -90f
                    rows.forEachIndexed { index, row ->
                        val sweep = row.optInt("count").toFloat() / total * 360f
                        drawArc(colors[index % colors.size], start, (sweep - 2f).coerceAtLeast(0.5f), false,
                            style = Stroke(width = 19.dp.toPx(), cap = StrokeCap.Round))
                        start += sweep
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(total.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("entries", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                rows.take(6).forEachIndexed { index, row ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(colors[index % colors.size]))
                        Text(row.optString("status").replace("_", " ").lowercase().replaceFirstChar { it.uppercase() },
                            Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(row.optInt("count").toString(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoreDistributionCard(array: JSONArray?) {
    val rows = jsonObjects(array).sortedBy { it.optInt("score") }
    val max = rows.maxOfOrNull { it.optInt("count") }?.coerceAtLeast(1) ?: 1
    ExpressiveCard {
        if (rows.isEmpty()) ProfileEmptyMessage("No score distribution is available.")
        else Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            rows.forEach { row ->
                val count = row.optInt("count")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(row.optInt("score").toString(), Modifier.width(24.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(progress = count.toFloat() / max,
                        modifier = Modifier.weight(1f).height(9.dp).clip(CircleShape))
                    Text(count.toString(), Modifier.width(34.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun RankedBarsCard(array: JSONArray?, nameKey: String, countKey: String) {
    val rows = jsonObjects(array).take(8)
    val max = rows.maxOfOrNull { it.optInt(countKey) }?.coerceAtLeast(1) ?: 1
    ExpressiveCard {
        if (rows.isEmpty()) ProfileEmptyMessage("No ranked data is available.")
        else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEachIndexed { index, row ->
                val count = row.optInt(countKey)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(row.optString(nameKey).ifBlank { "Other" }, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        Text(count.toString(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(progress = (count.toFloat() / max).coerceIn(0f, 1f),
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                        color = if (index % 2 == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary)
                }
            }
        }
    }
}

@Composable
private fun RankedTextCard(title: String, array: JSONArray?, nameKey: String, countKey: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            jsonObjects(array).take(5).forEach { row ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(row.optString(nameKey).replace("_", " "), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    Text(row.optInt(countKey).toString(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
            if (jsonObjects(array).isEmpty()) Text("No data", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ActivitySection(profile: JSONObject, onMediaClick: (String, Int) -> Unit) {
    val nodes = jsonObjects(profile.optJSONObject("activities")?.optJSONArray("nodes"))
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading("Your activity", "Latest list updates from AniList", Icons.Filled.Timeline)
        if (nodes.isEmpty()) ProfileEmptyMessage("No recent list activity was returned.")
        else nodes.forEach { item ->
            val media = item.optJSONObject("media") ?: JSONObject()
            val title = media.optJSONObject("title")?.optString("userPreferred").orEmpty()
            val cover = media.optJSONObject("coverImage")?.optString("large").orEmpty()
            val createdAt = item.optLong("createdAt")
            val status = item.optString("status").replace("_", " ").lowercase()
            val date = if (createdAt > 0) SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(createdAt * 1000)) else "Recent"
            Card(onClick = { if (media.optInt("id") > 0) onMediaClick(media.optString("type"), media.optInt("id")) },
                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (cover.isNotBlank()) AsyncImage(cover, title, Modifier.size(58.dp, 78.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title.ifBlank { "AniList activity" }, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOf(status, item.optString("progress").takeIf { it.isNotBlank() }?.let { "Progress $it" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        Text(date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SectionError(profile, "activities")
    }
}

@Composable
private fun SocialSection(profile: JSONObject) {
    val social = profile.optJSONObject("socialUsers")
    var selected by remember { mutableStateOf("followers") }
    val followers = social?.optJSONObject("followers")
    val following = social?.optJSONObject("following")
    val list = jsonObjects((if (selected == "followers") followers else following)?.optJSONArray("nodes"))
    val context = LocalContext.current
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionHeading("Your community", "AniList followers and following", Icons.Filled.Groups)
        SocialCountDisplay(
            followers = followers?.optJSONObject("pageInfo")?.optInt("total") ?: 0,
            following = following?.optJSONObject("pageInfo")?.optInt("total") ?: 0,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected == "followers", { selected = "followers" }, label = { Text("Followers") })
            FilterChip(selected == "following", { selected = "following" }, label = { Text("Following") })
        }
        if (list.isEmpty()) ProfileEmptyMessage("No users were returned for this list.")
        else list.forEach { user ->
            val username = user.optString("name")
            val avatar = user.optJSONObject("avatar")?.optString("medium").orEmpty()
            Card(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://anilist.co/user/${Uri.encode(username)}"))) } },
                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (avatar.isNotBlank()) AsyncImage(avatar, username, Modifier.size(48.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                    else Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Person, null)
                    }
                    Text(username, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Filled.OpenInNew, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SectionError(profile, "social")
    }
}

@Composable
private fun FavoritesSection(profile: JSONObject, onMediaClick: (String, Int) -> Unit) {
    val favourites = profile.optJSONObject("favourites")
    var selected by remember { mutableStateOf("anime") }
    val keys = listOf("anime", "manga", "characters", "staff", "studios")
    val current = favourites?.optJSONObject(selected)
    val nodes = jsonObjects(current?.optJSONArray("nodes"))
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SectionHeading("Your favourites", "The people and titles you have saved on AniList", Icons.Filled.Favorite)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            keys.forEach { key -> FilterChip(selected == key, { selected = key }, label = { Text(key.replaceFirstChar { it.uppercase() }) }) }
        }
        Text("${current?.optJSONObject("pageInfo")?.optInt("total") ?: 0} favourites",
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (nodes.isEmpty()) ProfileEmptyMessage("No favourites were returned for this collection.")
        else if (selected == "anime" || selected == "manga") {
            nodes.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { item -> FavouriteMediaCard(item, selected == "anime", Modifier.weight(1f), onMediaClick) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            nodes.forEach { item ->
                val name = if (selected == "characters" || selected == "staff")
                    item.optJSONObject("name")?.optString("full").orEmpty() else item.optString("name")
                val image = if (selected == "characters" || selected == "staff") item.optJSONObject("image")?.optString("large").orEmpty() else ""
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (image.isNotBlank()) AsyncImage(image, name, Modifier.size(54.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                    else Box(Modifier.size(54.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                        Icon(if (selected == "studios") Icons.Filled.Movie else Icons.Filled.Person, null)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(name.ifBlank { "AniList favourite" }, fontWeight = FontWeight.SemiBold)
                        Text(selected.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun FavouriteMediaCard(item: JSONObject, anime: Boolean, modifier: Modifier, onMediaClick: (String, Int) -> Unit) {
    val title = item.optJSONObject("title")?.optString("userPreferred").orEmpty()
    val cover = item.optJSONObject("coverImage")?.optString("large").orEmpty()
    Card(onClick = { onMediaClick(if (anime) "ANIME" else "MANGA", item.optInt("id")) }, modifier = modifier,
        shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            if (cover.isNotBlank()) AsyncImage(cover, title, Modifier.fillMaxWidth().height(176.dp), contentScale = ContentScale.Crop)
            else Box(Modifier.fillMaxWidth().height(176.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh))
            Text(title.ifBlank { "Untitled favourite" }, Modifier.padding(horizontal = 9.dp).padding(bottom = 9.dp),
                style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ReviewsSection(profile: JSONObject, onMediaClick: (String, Int) -> Unit) {
    val reviews = jsonObjects(profile.optJSONObject("reviews")?.optJSONArray("nodes"))
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading("Your reviews", "Your latest published AniList reviews", Icons.Filled.RateReview)
        if (reviews.isEmpty()) ProfileEmptyMessage("No published reviews were returned.")
        else reviews.forEach { item ->
            val media = item.optJSONObject("media") ?: JSONObject()
            val title = media.optJSONObject("title")?.optString("userPreferred").orEmpty()
            val cover = media.optJSONObject("coverImage")?.optString("large").orEmpty()
            val summary = item.optString("summary").ifBlank { item.optString("body") }
            Card(onClick = { if (media.optInt("id") > 0) onMediaClick(media.optString("type"), media.optInt("id")) },
                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (cover.isNotBlank()) AsyncImage(cover, title, Modifier.size(76.dp, 104.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(title.ifBlank { "AniList review" }, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        AssistChip(onClick = {}, label = { Text("Score ${formatScore(item.optDouble("score"))}") },
                            leadingIcon = { Icon(Icons.Filled.Star, null, Modifier.size(16.dp)) })
                        Text(summary.take(230).ifBlank { "Open the review on AniList to read more." },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        SectionError(profile, "reviews")
    }
}

@Composable
private fun MetricCard(label: String, value: Any, icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier, container: Color) {
    Card(modifier, shape = MaterialTheme.shapes.extraLarge, colors = CardDefaults.cardColors(containerColor = container)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
            Text(value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ScoreHighlight(label: String, value: Double, modifier: Modifier = Modifier) {
    Card(modifier, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Filled.Star, null, tint = MaterialTheme.colorScheme.tertiary)
            Column {
                Text(formatScore(value), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun GenreMiniCard(array: JSONArray?, title: String, modifier: Modifier = Modifier) {
    val top = jsonObjects(array).firstOrNull()
    Card(modifier, shape = MaterialTheme.shapes.large, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(top?.optString("genre") ?: "—", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(if (top != null) "${top.optInt("count")} entries" else "No genre data",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionHeading(title: String, subtitle: String? = null, icon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (icon != null) Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
            Box(Modifier.padding(9.dp)) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(19.dp)) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExpressiveCard(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun EmptyProfileCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String,
    description: String, actionLabel: String, onAction: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.padding(18.dp)) { Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            }
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onAction, shape = MaterialTheme.shapes.large) { Text(actionLabel) }
        }
    }
}

@Composable
private fun ProfileEmptyMessage(message: String) {
    Text(message, Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
        .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(16.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun SectionError(profile: JSONObject, key: String) {
    val message = profile.optJSONObject("sectionErrors")?.optString(key).orEmpty()
    if (message.isNotBlank()) Text("Some ${key.lowercase()} data could not load: $message",
        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

private fun statusCount(stats: JSONObject?, status: String): String =
    jsonObjects(stats?.optJSONArray("statuses")).firstOrNull { it.optString("status") == status }
        ?.optInt("count")?.toString() ?: "0"

private fun jsonObjects(array: JSONArray?): List<JSONObject> {
    if (array == null) return emptyList()
    return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}

private fun formatScore(value: Double): String =
    if (value.isNaN() || value <= 0.0) "—" else String.format(Locale.getDefault(), "%.1f", value)
