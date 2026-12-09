package com.ryko.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
    val isLiked: Boolean = false,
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
    LaunchedEffect(feedScope, feedReloadKey) {
        feedLoading = true
        feedError = null
        try {
            val loaded = AniListSocialFeedRepository.loadFeed(context, following = feedScope == "Following")
            posts.clear()
            posts.addAll(loaded.map { activity ->
                SocialPost(
                    id = activity.id, user = activity.author, handle = "@" + activity.author,
                    text = activity.body, media = activity.mediaTitle, cover = activity.coverUrl,
                    likes = activity.likeCount.toString(), replies = activity.replyCount.toString(),
                    avatar = activity.avatarUrl, timestamp = activity.timestamp,
                    activityType = activity.activityType, mediaType = activity.mediaType,
                    isLiked = activity.isLiked, isPinned = activity.isPinned,
                    isLocked = activity.isLocked, siteUrl = activity.siteUrl
                )
            })
        } catch (error: Exception) {
            posts.clear()
            feedError = error.message ?: "Unable to load AniList feed."
        } finally { feedLoading = false }
    }
    val visiblePosts = posts.filter { post ->
        when (feedFilter) {
            "Status" -> post.activityType == "ListActivity"
            "Anime" -> post.mediaType == "ANIME"
            "Manga" -> post.mediaType == "MANGA"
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
                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(if (tab == 0) "Feed" else "Forum", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                        Text(if (tab == 0) "Your anime community" else "Join the discussion", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = {}) { Icon(Icons.Default.Search, "Search") }
                    IconButton(onClick = {}) { Icon(Icons.Default.Refresh, "Refresh") }
                }
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Feed") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Forum") })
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
                                DropdownMenuItem(
                                    text = { Text("Feed preferences") },
                                    leadingIcon = { Icon(Icons.Default.Tune, null) },
                                    onClick = { showFeedOptions = false }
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
                        else -> LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(visiblePosts, key = { it.id }) { post ->
                                ActivityCard(post, onClick = { selectedPostId = post.id })
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = {}, label = { Icon(Icons.Default.FilterList, null); Text("Filters") })
                        AssistChip(onClick = {}, label = { Icon(Icons.Default.Sort, null); Text("Latest") })
                        AssistChip(onClick = {}, label = { Text("Categories") })
                    }
                    LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(socialThreads, key = { it.id }) { item ->
                            ThreadCard(item) { selectedThreadId = item.id; onThreadClick(item.id) }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                FloatingActionButton(onClick = { composer = true }, modifier = Modifier.padding(18.dp)) {
                    Icon(Icons.Default.Add, "Create")
                }
            }
        }
    }

    if (composer) {
        RykoRichTextComposerSheet(
            title = if (tab == 0) "Create a post" else "Create a thread",
            submitLabel = if (tab == 0) "Post" else "Create thread",
            onDismiss = { composer = false },
            onSubmit = { body ->
                if (tab == 0) {
                    posts.add(
                        0,
                        SocialPost(
                            id = (posts.maxOfOrNull { it.id } ?: 0) + 1,
                            user = "You",
                            handle = "@you",
                            text = body,
                            media = "",
                            cover = "",
                            likes = "0",
                            replies = "0"
                        )
                    )
                }
                composer = false
            }
        )
    }
}

@Composable
private fun ActivityCard(post: SocialPost, onClick: () -> Unit) {
    var liked by rememberSaveable(post.id) { mutableStateOf(false) }
    var bookmarked by rememberSaveable(post.id) { mutableStateOf(false) }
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
                if (post.isPinned) AssistChip(onClick = {}, label = { Text("Pinned") })
                IconButton(onClick = {}) { Icon(Icons.Default.MoreHoriz, "More") }
            }
            Text(post.text, style = MaterialTheme.typography.bodyLarge)
            if (post.media.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(post.cover, null, Modifier.size(64.dp, 88.dp).clip(RoundedCornerShape(9.dp)), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(if (post.activityType == "ListActivity") "AniList list update" else "Associated media", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(post.media, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { liked = !liked }) {
                        Icon(if (liked || post.isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Like", tint = if (liked || post.isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((post.likes.toIntOrNull()?.plus(if (liked && !post.isLiked) 1 else 0) ?: 0).toString(), style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onClick) {
                    Icon(Icons.Default.ChatBubbleOutline, null)
                    Text(" ${post.replies}")
                }
                IconButton(onClick = { bookmarked = !bookmarked }) {
                    Icon(if (bookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, "Bookmark")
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
                IconButton(onClick = {}) { Icon(Icons.Default.MoreHoriz, "More") }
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.FavoriteBorder, null); Text("  Like     ")
            Icon(Icons.Default.BookmarkBorder, null); Text("  Save     ")
            Icon(Icons.Default.ChatBubbleOutline, null); Text("  ${item.replies}")
        }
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
            Text("Like · Reply", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}
