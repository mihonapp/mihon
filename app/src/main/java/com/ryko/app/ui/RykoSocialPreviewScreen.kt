package com.ryko.app.ui

import android.content.Context
import android.text.format.DateUtils as AndroidDateUtils

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.runtime.snapshotFlow
import com.ryko.app.data.anilist.AniListTokenStore
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import com.ryko.app.data.social.AniListSocialFeedRepository

private data class SocialPost(
    val id: Int,
    val user: String,
    val handle: String,
    val text: String,
    val media: String,
    val cover: String,
    val likes: String,
    val replies: String,
    val avatar: String = "",
    val timestamp: String = "Recently",
    val activityType: String = "TextActivity",
    val mediaType: String = "",
    val status: String = "",
    val progress: String = "",
    val createdAt: Long = 0L,
    val isLiked: Boolean = false,
    val isSubscribed: Boolean = false,
    val isPinned: Boolean = false,
    val isLocked: Boolean = false,
    val siteUrl: String = ""
)
private data class SocialThread(
    val id: Int,
    val user: String,
    val title: String,
    val category: String,
    val body: String,
    val replies: Int,
    val cover: String
)

private val socialPosts = listOf(
    SocialPost(1, "Kaito", "@kaito", "Just finished this arc. The character writing and final reveal were incredible.", "The Fragrant Flower Blooms with Dignity", "https://s4.anilist.co/file/anilistcdn/media/manga/cover/large/b147858-2Q2JZ6v3uGkK.jpg", "2.4k", "184"),
    SocialPost(2, "Mira", "@mira", "Looking for something with great world-building and a memorable cast.", "Omniscient Reader", "https://s4.anilist.co/file/anilistcdn/media/manga/cover/large/b110925-7Vx3v7yQn1gL.jpg", "986", "72"),
    SocialPost(3, "Ren", "@ren", "This panel composition deserves more appreciation.", "Solo Leveling", "https://s4.anilist.co/file/anilistcdn/media/manga/cover/large/b105398-9xK7xjQv.jpg", "1.8k", "96")
)
private val socialThreads = listOf(
    SocialThread(101, "Aki", "Which manhwa has the best character development?", "General", "I want a story where the characters genuinely change over time. What are your picks?", 128, "https://s4.anilist.co/file/anilistcdn/media/manga/cover/large/b110925-7Vx3v7yQn1gL.jpg"),
    SocialThread(102, "Jin", "The Greatest Estate Developer — favourite moments", "Manhwa", "Lloyd's expressions never get old. Which moment made you laugh the most?", 64, "https://s4.anilist.co/file/anilistcdn/media/manga/cover/large/b132029-9mQ5Kx8v.jpg"),
    SocialThread(103, "Yuna", "Recommend a completed action series", "Recommendations", "Prefer strong pacing, satisfying fights and a proper ending.", 43, "https://s4.anilist.co/file/anilistcdn/media/manga/cover/large/b105398-9xK7xjQv.jpg")
)

@Composable
fun RykoSocialPreviewScreen(
    initialTab: Int = 0,
    mediaContext: String? = null,
    initialThreadId: Int? = null,
    showComposerOnOpen: Boolean = false,
    onThreadClick: (Int) -> Unit = {}
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    var selectedThreadId by rememberSaveable { mutableIntStateOf(initialThreadId ?: -1) }
    var selectedPostId by rememberSaveable { mutableIntStateOf(-1) }
    var composer by rememberSaveable { mutableStateOf(showComposerOnOpen) }
    var feedScope by rememberSaveable { mutableStateOf("Global") }
    var feedFilter by rememberSaveable { mutableStateOf("All") }
    var showFeedOptions by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val posts = remember { mutableStateListOf<SocialPost>() }
    var feedLoading by remember { mutableStateOf(true) }
    var feedError by remember { mutableStateOf<String?>(null) }
    var feedReloadKey by remember { mutableIntStateOf(0) }
    var nextPage by remember { mutableIntStateOf(2) }
    var hasNextPage by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var showConnectDialog by remember { mutableStateOf(false) }
    val feedListState = rememberLazyListState()
    val isAniListConnected = remember { AniListTokenStore.read(context) != null }
    val feedScopeCoroutine = rememberCoroutineScope()
    LaunchedEffect(feedScope, feedFilter, feedReloadKey) {
        feedLoading = true
        feedError = null
        try {
            val loaded = AniListSocialFeedRepository.loadFeed(context, page = 1, following = feedScope == "Following", filter = feedFilter)
            posts.clear()
            posts.addAll(loaded.activities.map { activity ->
                SocialPost(
                    id = activity.id, user = activity.author, handle = "@" + activity.author,
                    text = activity.body, media = activity.mediaTitle, cover = activity.coverUrl,
                    likes = activity.likeCount.toString(), replies = activity.replyCount.toString(),
                    avatar = activity.avatarUrl, timestamp = activity.timestamp, createdAt = activity.createdAt,
                    activityType = activity.activityType, mediaType = activity.mediaType, status = activity.status, progress = activity.progress, isSubscribed = activity.isSubscribed,
                    isLiked = activity.isLiked, isPinned = activity.isPinned,
                    isLocked = activity.isLocked, siteUrl = activity.siteUrl
                )
            })
            nextPage = 2
            hasNextPage = loaded.hasNextPage
        } catch (error: Exception) {
            posts.clear()
            feedError = error.message ?: "Unable to load AniList feed."
        } finally { feedLoading = false }
        if (feedError == null) {
            snapshotFlow {
                val lastVisible = feedListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                Triple(
                    lastVisible >= (posts.count { post -> when (feedFilter) { "Status" -> post.activityType == "TextActivity"; "Anime" -> post.activityType == "ListActivity" && post.mediaType == "ANIME"; "Manga" -> post.activityType == "ListActivity" && post.mediaType == "MANGA"; else -> true } } - 4).coerceAtLeast(0),
                    loadingMore,
                    hasNextPage
                )
            }.collect { (nearEnd, isLoadingMore, moreAvailable) ->
                if (nearEnd && moreAvailable && !isLoadingMore && !feedLoading) {
                    loadingMore = true
                    try {
                        val next = AniListSocialFeedRepository.loadFeed(context, page = nextPage, following = feedScope == "Following", filter = feedFilter)
                        val existing = posts.map { it.id }.toHashSet()
                        posts.addAll(next.activities.filter { it.id !in existing }.map { activity ->
                            SocialPost(
                                id = activity.id, user = activity.author, handle = "@" + activity.author,
                                text = activity.body, media = activity.mediaTitle, cover = activity.coverUrl,
                                likes = activity.likeCount.toString(), replies = activity.replyCount.toString(),
                                avatar = activity.avatarUrl, timestamp = activity.timestamp, createdAt = activity.createdAt,
                                activityType = activity.activityType, mediaType = activity.mediaType, isSubscribed = activity.isSubscribed,
                                isLiked = activity.isLiked, isPinned = activity.isPinned,
                                isLocked = activity.isLocked, siteUrl = activity.siteUrl
                            )
                        })
                        nextPage++
                        hasNextPage = next.hasNextPage
                    } catch (error: Exception) {
                        feedError = error.message ?: "Could not load more activities."
                    } finally { loadingMore = false }
                }
            }
        }
    }
    val visiblePosts = posts.filter { post ->
        when (feedFilter) {
            "Status" -> post.activityType == "TextActivity"
            "Anime" -> post.activityType == "ListActivity" && post.mediaType == "ANIME"
            "Manga" -> post.activityType == "ListActivity" && post.mediaType == "MANGA"
            else -> true
        }
    }
    val thread = socialThreads.firstOrNull { it.id == selectedThreadId }
    val selectedPost = posts.firstOrNull { it.id == selectedPostId }

    when {
        selectedPost != null -> {
            RykoFeedActivityDetailScreen(
                post = RykoFeedUiPost(
                    id = selectedPost.id,
                    author = selectedPost.user,
                    handle = selectedPost.handle,
                    body = selectedPost.text,
                    timestamp = selectedPost.timestamp,
                    mediaTitle = selectedPost.media.takeIf { it.isNotBlank() },
                    coverUrl = selectedPost.cover.takeIf { it.isNotBlank() },
                    likeCount = selectedPost.likes.replace(Regex("[^0-9]"), "").toIntOrNull() ?: 0,
                    replyCount = selectedPost.replies.toIntOrNull() ?: 0,
                    isLiked = selectedPost.isLiked,
                    isPinned = selectedPost.isPinned,
                    isLocked = selectedPost.isLocked
                ),
                onBack = { selectedPostId = -1 }
            )
        }
        thread != null -> {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { selectedThreadId = -1 }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                    Text("Discussion", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item { ThreadDetailCard(thread) }
                    item { Text("Replies", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                    items(listOf("Mika", "Haruto", "Sora")) { name -> ReplyRow(name) }
                }
            }
        }
        else -> {
            Column(Modifier.fillMaxSize()) {
                if (tab == 1) {
                    Text(
                        "Forum",
                        Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                if (!mediaContext.isNullOrBlank()) {
                    Text(mediaContext, Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (tab == 0) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("Following", "Global").forEach { scope ->
                            Surface(
                                onClick = { feedScope = scope },
                                modifier = Modifier.weight(1f).height(58.dp),
                                shape = RoundedCornerShape(18.dp),
                                color = if (feedScope == scope) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                    Icon(
                                        if (scope == "Following") Icons.Default.Groups else Icons.Default.Public,
                                        contentDescription = null,
                                        tint = if (feedScope == scope) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "  $scope",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (feedScope == scope) FontWeight.Bold else FontWeight.Medium,
                                        color = if (feedScope == scope) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        Box {
                            IconButton(onClick = { showFeedOptions = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Feed options")
                            }
                            DropdownMenu(expanded = showFeedOptions, onDismissRequest = { showFeedOptions = false }) {
                                DropdownMenuItem(
                                    text = { Text("Refresh feed") },
                                    leadingIcon = { Icon(Icons.Default.Refresh, null) },
                                    onClick = { showFeedOptions = false; feedReloadKey++ }
                                )
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val filterItems = listOf(
                            Triple("All", Icons.Default.Layers, "All"),
                            Triple("Status", Icons.Default.Sort, "Status"),
                            Triple("Anime", Icons.Default.Tv, "Anime"),
                            Triple("Manga", Icons.Default.MenuBook, "Manga")
                        )
                        filterItems.forEach { (label, icon, key) ->
                            FilterChip(
                                selected = feedFilter == key,
                                onClick = { feedFilter = key },
                                label = { Text(label, style = MaterialTheme.typography.titleSmall) },
                                leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                                shape = RoundedCornerShape(50)
                            )
                        }
                    }
                    when {
                        feedLoading -> {
                            Column(Modifier.fillMaxWidth().padding(top = 42.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator()
                                Text("Loading AniList activities…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        feedError != null -> {
                            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Default.CloudOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(34.dp))
                                Text(feedError.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                                Button(onClick = { feedReloadKey++ }) { Text("Try again") }
                            }
                        }
                        visiblePosts.isEmpty() -> {
                            Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("No activities found", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("Try another feed filter.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        else -> LazyColumn(state = feedListState, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            visiblePosts.forEachIndexed { index, post ->
                                val day = feedDayLabel(context, post.createdAt)
                                val previousDay = visiblePosts.getOrNull(index - 1)?.let { feedDayLabel(context, it.createdAt) }
                                if (index == 0 || day != previousDay) {
                                    item(key = "feed-day-$index") {
                                        Text(
                                            day,
                                            Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                item(key = post.id) {
                                ActivityCard(
                                    post = post,
                                    onClick = { selectedPostId = post.id },
                                    onLikeClick = {
                                        if (!isAniListConnected) showConnectDialog = true
                                        else feedScopeCoroutine.launch {
                                            try {
                                                AniListSocialFeedRepository.toggleActivityLike(context, post.id)
                                                val index = posts.indexOfFirst { it.id == post.id }
                                                if (index >= 0) {
                                                    val current = posts[index]
                                                    val count = current.likes.toIntOrNull() ?: 0
                                                    val nextLiked = !current.isLiked
                                                    posts[index] = current.copy(
                                                        isLiked = nextLiked,
                                                        likes = (count + if (nextLiked) 1 else -1).coerceAtLeast(0).toString()
                                                    )
                                                }
                                            } catch (error: Exception) {
                                                feedError = error.message ?: "Could not update like."
                                            }
                                        }
                                    },
                                    onSubscribeClick = {
                                        if (!isAniListConnected) showConnectDialog = true
                                        else feedScopeCoroutine.launch {
                                            val index = posts.indexOfFirst { it.id == post.id }
                                            if (index >= 0) {
                                                val current = posts[index]
                                                val nextSubscribed = !current.isSubscribed
                                                try {
                                                    AniListSocialFeedRepository.toggleActivitySubscription(context, post.id, nextSubscribed)
                                                    posts[index] = current.copy(isSubscribed = nextSubscribed)
                                                } catch (error: Exception) {
                                                    feedError = error.message ?: "Could not update subscription."
                                                }
                                            }
                                        }
                                    },
                                    onSubscribeClick = {
                                        if (!isAniListConnected) showConnectDialog = true
                                        else feedScopeCoroutine.launch {
                                            val index = posts.indexOfFirst { it.id == post.id }
                                            if (index >= 0) {
                                                val current = posts[index]
                                                val nextSubscribed = !current.isSubscribed
                                                try {
                                                    AniListSocialFeedRepository.toggleActivitySubscription(context, post.id, nextSubscribed)
                                                    posts[index] = current.copy(isSubscribed = nextSubscribed)
                                                } catch (error: Exception) {
                                                    feedError = error.message ?: "Could not update subscription."
                                                }
                                            }
                                        }
                                    }
                                )
                                }
                            }
                            item {
                                if (loadingMore) {
                                    Row(Modifier.fillMaxWidth().padding(18.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        Text("  Loading more activities…", style = MaterialTheme.typography.labelMedium)
                                    }
                                } else if (!hasNextPage && visiblePosts.isNotEmpty()) {
                                    Text("You're all caught up", Modifier.fillMaxWidth().padding(18.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(socialThreads, key = { it.id }) { item ->
                            ThreadCard(item) { selectedThreadId = item.id; onThreadClick(item.id) }
                        }
                    }
                }
            }
        }
    }

    if (showConnectDialog) {
        AlertDialog(onDismissRequest = { showConnectDialog = false }, title = { Text("Connect AniList to like") }, text = { Text("AniList requires an account to like activities. You can browse the public Global feed without connecting. Open Account and connect your AniList profile to use likes.") }, confirmButton = { TextButton(onClick = { showConnectDialog = false }) { Text("Got it") } })
    }

}

@Composable
private fun ActivityCard(post: SocialPost, onClick: () -> Unit, onLikeClick: () -> Unit, onSubscribeClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (post.avatar.isNotBlank()) {
                    AsyncImage(post.avatar, contentDescription = post.user + " avatar", modifier = Modifier.size(40.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                } else Avatar(post.user)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(post.user, fontWeight = FontWeight.Bold)
                    Text(post.handle + " · " + post.timestamp, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (post.isPinned) Text("PINNED", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                IconButton(onClick = onSubscribeClick) {
                    Icon(
                        if (post.isSubscribed) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        contentDescription = if (post.isSubscribed) "Unsubscribe from activity" else "Subscribe to activity",
                        tint = if (post.isSubscribed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (post.activityType == "ListActivity") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (post.cover.isNotBlank()) {
                        AsyncImage(post.cover, null, Modifier.size(52.dp, 72.dp).clip(RoundedCornerShape(9.dp)), contentScale = ContentScale.Crop)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(post.media, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            (post.status.ifBlank { "Updated" }.replace('_', ' ').replaceFirstChar { it.uppercase() } + if (post.progress.isNotBlank()) " " + post.progress else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(if (post.mediaType == "MANGA") "Manga" else "Anime", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                Text(post.text, style = MaterialTheme.typography.bodyLarge, lineHeight = MaterialTheme.typography.bodyLarge.lineHeight * 1.25f)
                if (post.media.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (post.cover.isNotBlank()) AsyncImage(post.cover, null, Modifier.size(48.dp, 66.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("Associated media", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            Text(post.media, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Icon(Icons.Default.ChatBubbleOutline, null, modifier = Modifier.size(19.dp))
                    Text(" ${post.replies}")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onLikeClick, modifier = Modifier.size(40.dp)) {
                        Icon(if (post.isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Like", tint = if (post.isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                    Text(post.likes, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ThreadCard(item: SocialThread, onClick: () -> Unit) {
    Card(onClick = onClick, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(item.user)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(item.user, fontWeight = FontWeight.Bold)
                    Text("24 min ago", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(item.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(item.body, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(item.cover, null, Modifier.size(48.dp, 64.dp).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(item.category, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    Text("${item.replies} replies · Open discussion", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onClick) { Icon(Icons.Default.ChatBubbleOutline, null); Text(" ${item.replies} replies") }
            }
        }
    }
}

@Composable
private fun ThreadDetailCard(item: SocialThread) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(item.user)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(item.user, fontWeight = FontWeight.Bold)
                Text("Posted recently", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(item.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(item.body, style = MaterialTheme.typography.bodyLarge)
        AsyncImage(item.cover, null, Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.Crop)
        HorizontalDivider()
    }
}

@Composable
private fun Avatar(label: String) {
    Surface(Modifier.size(40.dp), shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Box(contentAlignment = Alignment.Center) { Text(label.take(1), fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun ReplyRow(name: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Avatar(name)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(name, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
            Text("I agree. The character writing is what makes this series stand out.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private fun feedDayLabel(context: Context, createdAtSeconds: Long): String {
    if (createdAtSeconds <= 0L) return "Recent activity"
    val millis = createdAtSeconds * 1000L
    return when {
        AndroidDateUtils.isToday(millis) -> "Today"
        AndroidDateUtils.isToday(millis + AndroidDateUtils.DAY_IN_MILLIS) -> "Yesterday"
        else -> AndroidDateUtils.formatDateTime(
            context,
            millis,
            AndroidDateUtils.FORMAT_SHOW_DATE or AndroidDateUtils.FORMAT_NO_YEAR
        )
    }
}
