package com.ryko.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.TextButton
import com.ryko.app.ui.components.RykoConnectedButtonGroup
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.ryko.app.data.anilist.AniListAccountApi
import com.ryko.app.data.anilist.AniListTokenStore
import com.ryko.app.data.anilist.AniListViewer
import com.ryko.app.data.anilist.AniListSyncRepository
import kotlinx.coroutines.launch

private data class ProfileSection(val title: String, val icon: ImageVector)

private val profileSections = listOf(
    ProfileSection("Overview", Icons.Filled.Person),
    ProfileSection("Anime", Icons.Filled.Tv),
    ProfileSection("Manga", Icons.Filled.Book),
    ProfileSection("Statistics", Icons.Filled.BarChart),
    ProfileSection("Activity", Icons.Filled.History),
    ProfileSection("Social", Icons.Filled.People),
    ProfileSection("Favorites", Icons.Filled.Favorite),
    ProfileSection("Reviews", Icons.Filled.Star),
)

@Composable
fun ProfileScreen(onSettingsClick: () -> Unit = {}, onAniListConnect: () -> Unit = {}) {
    var selectedSection by remember { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item {
            ProfileHeader(
                onEdit = { },
                onNotifications = { },
                onSettings = onSettingsClick,
            )
        }
        item { AniListAccountCard(onConnect = onAniListConnect) }
        item {
            ProfileSectionNavigation(
                selectedIndex = selectedSection,
                onSelect = { selectedSection = it },
            )
        }
        item {
            when (selectedSection) {
                0 -> ProfileOverview()
                1 -> ProfileCollectionSection(
                    title = "Anime",
                    subtitle = "Your anime list will appear here after AniList is connected.",
                    stats = listOf("Watching" to "—", "Completed" to "—", "Planning" to "—"),
                )
                2 -> ProfileCollectionSection(
                    title = "Manga",
                    subtitle = "Your manga, manhwa and manhua list will appear here after AniList is connected.",
                    stats = listOf("Reading" to "—", "Completed" to "—", "Planning" to "—"),
                )
                3 -> ProfileInfoSection(
                    title = "Statistics",
                    description = "Your anime and manga totals, watch time, chapters, scores and genre breakdowns will appear here.",
                )
                4 -> ProfileInfoSection(
                    title = "Activities",
                    description = "Your recent anime progress, manga updates, list changes and other AniList activities will appear here.",
                )
                5 -> ProfileInfoSection(
                    title = "Social",
                    description = "Your AniList followers and following will appear here.",
                )
                6 -> ProfileInfoSection(
                    title = "Favorites",
                    description = "Your favourite anime, manga, characters, staff and studios will appear here.",
                )
                else -> ProfileInfoSection(
                    title = "Reviews",
                    description = "Reviews you publish on AniList will appear here.",
                )
            }
        }
    }
}


@Composable
private fun AniListAccountCard(onConnect: () -> Unit) {
    val context = LocalContext.current
    var viewer by remember { mutableStateOf<AniListViewer?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var connected by remember { mutableStateOf(false) }
    val authConnected by AniListTokenStore.connected.collectAsState()
    var syncing by remember { mutableStateOf(false) }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(authConnected) {
        val token = AniListTokenStore.read(context)
        connected = authConnected
        if (token != null) {
            loading = true
            runCatching { AniListAccountApi.viewer(token) }
                .onSuccess { viewer = it }
                .onFailure {
                    error = it.message ?: "Unable to load AniList account."
                    if (error?.contains("expired", ignoreCase = true) == true) {
                        AniListTokenStore.clear(context)
                        connected = false
                    }
                }
            loading = false
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("AniList account", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            when {
                loading -> Text("Loading your AniList profile…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                viewer != null -> {
                    Text(viewer!!.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Connected • AniList user #${viewer!!.id}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary)
                }
                connected -> Text("AniList is connected, but the profile could not be loaded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> Text("Connect your account to import and edit your anime and manga lists.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            syncMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            if (!connected) {
                TextButton(onClick = onConnect) { Text("Connect AniList") }
            } else {
                TextButton(enabled = !syncing && viewer != null, onClick = {
                    scope.launch {
                        syncing = true
                        syncMessage = null
                        val token = AniListTokenStore.read(context)
                        runCatching {
                            require(!token.isNullOrBlank()) { "AniList login is missing. Reconnect your account." }
                            AniListSyncRepository(context).sync(token, viewer!!.id)
                        }.onSuccess { result ->
                            syncMessage = "Synced ${result.animeCount} anime and ${result.mangaCount} manga entries."
                        }.onFailure { syncMessage = it.message ?: "AniList sync failed." }
                        syncing = false
                    }
                }) { Text(if (syncing) "Syncing lists…" else "Sync anime & manga lists") }
                TextButton(onClick = {
                    AniListTokenStore.clear(context)
                    connected = false
                    viewer = null
                    error = null
                    syncMessage = null
                }) { Text("Disconnect AniList") }
            }
        }
    }
}

@Composable
private fun ProfileHeader(
    onEdit: () -> Unit,
    onNotifications: () -> Unit,
    onSettings: () -> Unit,
) {
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.secondaryContainer,
                            MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    ),
                )
                .padding(16.dp),
            contentAlignment = Alignment.TopEnd,
        ) {
            Surface(
                onClick = onSettings,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                modifier = Modifier.size(58.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "Profile settings",
                        modifier = Modifier.size(29.dp),
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 0.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .offset(y = (-66).dp)
                        .size(112.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary,
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "R",
                        color = MaterialTheme.colorScheme.onPrimary,
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    modifier = Modifier.padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ProfileActionButton(Icons.Filled.Edit, "Edit profile", onEdit)
                    ProfileActionButton(Icons.Filled.Notifications, "Notifications", onNotifications)
                }
            }

            Text(
                text = "RykoUser",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(50),
            ) {
                Text(
                    text = "Level 1",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 9.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Joined date will appear after profile data is available",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun ProfileActionButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.size(72.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(27.dp),
            )
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ProfileSectionNavigation(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var moreExpanded by remember { mutableStateOf(false) }
    val primary = listOf("Overview", "Anime", "Manga")
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RykoConnectedButtonGroup(
            options = primary,
            selected = profileSections.getOrNull(selectedIndex)?.title?.takeIf { it in primary } ?: "Overview",
            onSelect = { label -> onSelect(primary.indexOf(label)) },
            modifier = Modifier.weight(1f),
        )
        Box {
            TextButton(onClick = { moreExpanded = true }) {
                Text(if (selectedIndex >= 3) profileSections[selectedIndex].title else "More")
            }
            DropdownMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
                profileSections.drop(3).forEachIndexed { offset, section ->
                    DropdownMenuItem(
                        text = { Text(section.title) },
                        leadingIcon = { Icon(section.icon, contentDescription = null) },
                        onClick = { onSelect(offset + 3); moreExpanded = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileOverview() {
    Column(
        modifier = Modifier.padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        ProfileSectionTitle("Recent Updates", "Demo content")
        ProfileUpdateCard(
            title = "Anime progress",
            detail = "Your recently updated anime entries will appear here.",
            icon = Icons.Filled.Tv,
        )
        ProfileUpdateCard(
            title = "Manga progress",
            detail = "Your recently updated manga entries will appear here.",
            icon = Icons.Filled.Book,
        )

        ProfileSectionTitle("Your Collection", "AniList data pending")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileStatCard("—", "Anime entries", Modifier.weight(1f))
            ProfileStatCard("—", "Manga entries", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProfileStatCard("—", "Episodes watched", Modifier.weight(1f))
            ProfileStatCard("—", "Chapters read", Modifier.weight(1f))
        }
        ProfileSectionTitle("Quick access", null)
        Text(
            text = "Choose Anime, Manga, Statistics, Activity, Social, Favorites or Reviews from the tabs above.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProfileCollectionSection(
    title: String,
    subtitle: String,
    stats: List<Pair<String, String>>,
) {
    Column(
        modifier = Modifier.padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProfileSectionTitle(title, "Personal list")
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            stats.forEach { (label, value) ->
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Text(
            text = "Your entries will be loaded from AniList after account integration.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProfileInfoSection(title: String, description: String) {
    Column(
        modifier = Modifier.padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProfileSectionTitle(title, null)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Text(
                text = description,
                modifier = Modifier.padding(18.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProfileSectionTitle(title: String, trailing: String?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProfileUpdateCard(
    title: String,
    detail: String,
    icon: ImageVector,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ProfileStatCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
