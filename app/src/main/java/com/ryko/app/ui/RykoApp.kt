package com.ryko.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import android.net.Uri
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ryko.app.ui.screens.BrowseScreen
import com.ryko.app.ui.screens.CharacterScreen
import com.ryko.app.ui.screens.HomeScreen
import com.ryko.app.ui.screens.RykoDiscussionScreen
import com.anisync.android.presentation.forum.ForumMediaThreadsScreen
import com.anisync.android.presentation.forum.ForumThreadInputScreen
import com.anisync.android.presentation.review.ReviewDetailScreen
import com.anisync.android.presentation.review.WriteReviewScreen
import com.ryko.app.ui.screens.MediaDetailsScreen
import com.ryko.app.ui.screens.NewsScreen
import com.ryko.app.ui.screens.PlaceholderScreen
import com.ryko.app.ui.screens.ProfileScreen
import com.ryko.app.ui.screens.PrivateScreen
import com.ryko.app.ui.screens.LibraryScreen
import com.ryko.app.ui.screens.SettingsScreen
import com.ryko.app.ui.screens.VideoPlayerScreen
import com.ryko.app.ui.theme.AppearanceSettings
import com.ryko.app.ui.RykoSocialSessionViewModel
import com.anisync.android.integration.RykoSocialScreen
import com.anisync.android.integration.RykoSocialThreadScreen
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private data class Destination(
    val route: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun NewsHubScreen(onAniListConnect: () -> Unit) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val socialSession: RykoSocialSessionViewModel = hiltViewModel()
    val sessionReady by socialSession.sessionReady.collectAsStateWithLifecycle()
    val sessionAvailable by socialSession.sessionAvailable.collectAsStateWithLifecycle()

    LifecycleResumeEffect(socialSession) {
        socialSession.syncFromRyko()
        onPauseOrDispose { }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = selectedTab) {
            listOf("News", "Feed", "Forum").forEachIndexed { index, label ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        when (selectedTab) {
            0 -> NewsScreen()
            1, 2 -> RykoSocialScreen(
                appSettings = socialSession.appSettings,
                toastManager = socialSession.toastManager,
                whatsNewStore = socialSession.whatsNewStore,
                rateLimitMonitor = socialSession.rateLimitMonitor,
                linkPreviewProvider = socialSession.linkPreviewProvider,
                sessionReady = sessionReady,
                sessionAvailable = sessionAvailable,
                onConnectAniList = onAniListConnect,
                showTabs = false,
                initialTab = selectedTab - 1,
            )
        }
    }
}

@Composable
fun RykoApp(
    onAniListConnect: () -> Unit,
    appearanceSettings: AppearanceSettings,
    onAppearanceSettingsChange: (AppearanceSettings) -> Unit,
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar = currentDestination?.route != "settings" && currentDestination?.route != "private" && currentDestination?.route != "video/player/{videoId}?title={title}&subtitle={subtitle}"
    val destinations = listOf(
        Destination("home", "Home", Icons.Filled.Home),
        Destination("feed", "Feed", Icons.Filled.Explore),
        Destination("library", "Library", Icons.Filled.Bookmarks),
        Destination("news", "News", Icons.Filled.Newspaper),
        Destination("profile", "Profile", Icons.Filled.Person),
    )

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                val floating = appearanceSettings.navigationStyle == AppearanceSettings.NAV_PILL
                val minimal = appearanceSettings.navigationStyle == AppearanceSettings.NAV_MINIMAL
                val barModifier = if (floating) {
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .navigationBarsPadding()
                } else Modifier.navigationBarsPadding()
                NavigationBar(
                    modifier = barModifier,
                    containerColor = when {
                        floating -> androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh
                        minimal -> androidx.compose.material3.MaterialTheme.colorScheme.background
                        else -> androidx.compose.material3.MaterialTheme.colorScheme.surface
                    },
                    tonalElevation = if (minimal) 0.dp else 3.dp,
                ) {
                    destinations.forEach { destination ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route?.startsWith(destination.route) == true
                        } == true
                        val iconScale by animateFloatAsState(
                            targetValue = if (selected) 1.12f else 1f,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "navigation-icon-scale",
                        )
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                val route = destination.route
                                navController.navigate(route) {
                                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    destination.icon,
                                    contentDescription = destination.label,
                                    modifier = Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale },
                                )
                            },
                            label = { Text(destination.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.statusBarsPadding().padding(innerPadding).consumeWindowInsets(innerPadding),
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(180)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(180)) },
        ) {
            composable("home") {
                HomeScreen(
                    onSearchClick = { navController.navigate("browse?focus=true&type=All") { launchSingleTop = true } },
                    onBrowseClick = { type -> navController.navigate("browse?focus=false&type=$type") { launchSingleTop = true } },
                    onMediaClick = { type, id -> navController.navigate("details/$type/$id") },
                )
            }
            composable(
                route = "browse?focus={focus}&type={type}",
                enterTransition = { slideInVertically(tween(240)) { -it } + fadeIn(tween(180)) },
                exitTransition = { slideOutVertically(tween(180)) { -it } + fadeOut(tween(160)) },
                popEnterTransition = { fadeIn(tween(180)) },
                popExitTransition = { slideOutVertically(tween(180)) { -it } + fadeOut(tween(160)) },
                arguments = listOf(
                    navArgument("focus") { type = NavType.BoolType; defaultValue = false },
                    navArgument("type") { type = NavType.StringType; defaultValue = "All" },
                ),
            ) { entry ->
                BrowseScreen(
                    focusSearch = entry.arguments?.getBoolean("focus") == true,
                    initialType = entry.arguments?.getString("type") ?: "All",
                    onMediaClick = { type, id -> navController.navigate("details/$type/$id") },
                )
            }
            composable(
                route = "details/{mediaType}/{mediaId}",
                enterTransition = { slideInHorizontally(tween(260)) { it / 14 } + fadeIn(tween(220)) },
                exitTransition = { slideOutHorizontally(tween(180)) { -it / 24 } + fadeOut(tween(160)) },
                popEnterTransition = { slideInHorizontally(tween(240)) { -it / 14 } + fadeIn(tween(220)) },
                popExitTransition = { slideOutHorizontally(tween(180)) { it / 24 } + fadeOut(tween(160)) },
                arguments = listOf(
                    navArgument("mediaType") { type = NavType.StringType },
                    navArgument("mediaId") { type = NavType.IntType },
                ),
            ) { entry ->
                val mediaType = entry.arguments?.getString("mediaType") ?: "anime"
                val mediaId = entry.arguments?.getInt("mediaId") ?: -1
                val title = mediaId.toString()
                MediaDetailsScreen(
                    title = title,
                    mediaType = mediaType,
                    onBack = { navController.popBackStack() },
                    onCharacterClick = { id -> navController.navigate("character/$id") },
                    mediaId = mediaId,
                    viewModelStoreOwner = entry,
                    onMediaClick = { type, id -> navController.navigate("details/$type/$id") },
                    onAniListConnect = onAniListConnect,
                    onUserClick = { username -> navController.navigate("profile/user/" + Uri.encode(username)) },
                    onForumMediaClick = { id, mediaTitle -> navController.navigate("forum/media/" + id + "/" + Uri.encode(mediaTitle)) },
                    onForumCreateThreadClick = { id, mediaTitle, cover -> navController.navigate("forum/create/" + id + "/" + Uri.encode(mediaTitle) + "?cover=" + Uri.encode(cover.orEmpty())) },
                    onForumThreadClick = { threadId -> navController.navigate("forum/thread/" + threadId) },
                    onReviewClick = { reviewId, type -> navController.navigate("review/" + reviewId + "/" + type) },
                    onWriteReviewClick = { id, mediaTitle -> navController.navigate("write-review/" + id + "/" + Uri.encode(mediaTitle)) },
                )
            }
            composable(
                route = "character/{characterId}",
                arguments = listOf(navArgument("characterId") { type = NavType.StringType }),
            ) { entry ->
                CharacterScreen(
                    characterId = entry.arguments?.getString("characterId") ?: "kairo-ren",
                    onBack = { navController.popBackStack() },
                )
            }
            composable("library") {
                LibraryScreen(onMediaClick = { type, id -> navController.navigate("details/$type/$id") })
            }
            composable("feed") {
                val socialSession: RykoSocialSessionViewModel = hiltViewModel()
                val sessionReady by socialSession.sessionReady.collectAsStateWithLifecycle()
                val sessionAvailable by socialSession.sessionAvailable.collectAsStateWithLifecycle()

                LifecycleResumeEffect(socialSession) {
                    socialSession.syncFromRyko()
                    onPauseOrDispose { }
                }

                RykoSocialScreen(
                    appSettings = socialSession.appSettings,
                    toastManager = socialSession.toastManager,
                    whatsNewStore = socialSession.whatsNewStore,
                    rateLimitMonitor = socialSession.rateLimitMonitor,
                    linkPreviewProvider = socialSession.linkPreviewProvider,
                    sessionReady = sessionReady,
                    sessionAvailable = sessionAvailable,
                    onConnectAniList = onAniListConnect,
                )
            }
            composable(
                route = "forum/media/{mediaId}/{mediaTitle}",
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.IntType },
                    navArgument("mediaTitle") { type = NavType.StringType },
                ),
            ) { entry ->
                ForumMediaThreadsScreen(
                    mediaTitle = entry.arguments?.getString("mediaTitle").orEmpty(),
                    onBackClick = { navController.popBackStack() },
                    onThreadClick = { threadId, _ -> navController.navigate("forum/thread/" + threadId) },
                    onThreadCommentClick = { threadId, _ -> navController.navigate("forum/thread/" + threadId) },
                    onUserClick = { username -> navController.navigate("profile/user/" + Uri.encode(username)) },
                    onCreateThread = {
                        val mediaId = entry.arguments?.getInt("mediaId") ?: -1
                        val mediaTitle = entry.arguments?.getString("mediaTitle").orEmpty()
                        navController.navigate("forum/create/" + mediaId + "/" + Uri.encode(mediaTitle) + "?cover=")
                    },
                )
            }
            composable(
                route = "forum/create/{mediaId}/{mediaTitle}?cover={mediaCoverUrl}",
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.IntType },
                    navArgument("mediaTitle") { type = NavType.StringType },
                    navArgument("mediaCoverUrl") { type = NavType.StringType; defaultValue = "" },
                ),
            ) {
                ForumThreadInputScreen(
                    onBackClick = { navController.popBackStack() },
                    onThreadCreated = { navController.popBackStack() },
                )
            }
            composable(
                route = "review/{reviewId}/{mediaType}",
                arguments = listOf(
                    navArgument("reviewId") { type = NavType.IntType },
                    navArgument("mediaType") { type = NavType.StringType },
                ),
            ) { entry ->
                val mediaType = entry.arguments?.getString("mediaType") ?: "anime"
                ReviewDetailScreen(
                    reviewId = entry.arguments?.getInt("reviewId") ?: -1,
                    onBackClick = { navController.popBackStack() },
                    onUserClick = { username -> navController.navigate("profile/user/" + Uri.encode(username)) },
                    onMediaClick = { id -> navController.navigate("details/" + mediaType + "/" + id) },
                )
            }
            composable(
                route = "write-review/{mediaId}/{mediaTitle}",
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.IntType },
                    navArgument("mediaTitle") { type = NavType.StringType },
                ),
            ) {
                WriteReviewScreen(
                    onBackClick = { navController.popBackStack() },
                    onReviewSaved = { navController.popBackStack() },
                )
            }
            composable(
                route = "forum/thread/{threadId}",
                arguments = listOf(navArgument("threadId") { type = NavType.IntType }),
            ) { entry ->
                val socialSession: RykoSocialSessionViewModel = hiltViewModel()
                val sessionReady by socialSession.sessionReady.collectAsStateWithLifecycle()
                val sessionAvailable by socialSession.sessionAvailable.collectAsStateWithLifecycle()

                LifecycleResumeEffect(socialSession) {
                    socialSession.syncFromRyko()
                    onPauseOrDispose { }
                }

                RykoSocialThreadScreen(
                    threadId = entry.arguments?.getInt("threadId") ?: -1,
                    appSettings = socialSession.appSettings,
                    toastManager = socialSession.toastManager,
                    whatsNewStore = socialSession.whatsNewStore,
                    rateLimitMonitor = socialSession.rateLimitMonitor,
                    linkPreviewProvider = socialSession.linkPreviewProvider,
                    sessionReady = sessionReady,
                    sessionAvailable = sessionAvailable,
                    onBack = { navController.popBackStack() },
                    onConnectAniList = onAniListConnect,
                )
            }
            composable(
                route = "video/player/{videoId}?title={title}&subtitle={subtitle}",
                arguments = listOf(
                    navArgument("videoId") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType; defaultValue = "Video" },
                    navArgument("subtitle") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                VideoPlayerScreen(
                    videoId = entry.arguments?.getString("videoId").orEmpty(),
                    title = entry.arguments?.getString("title") ?: "Video",
                    subtitle = entry.arguments?.getString("subtitle").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onVideoClick = { id, nextTitle, nextSubtitle ->
                        navController.navigate("video/player/$id?title=${Uri.encode(nextTitle)}&subtitle=${Uri.encode(nextSubtitle)}")
                    },
                )
            }
            composable("news") { NewsHubScreen(onAniListConnect = onAniListConnect) }
            composable("profile") {
                ProfileScreen(
                    onSettingsClick = { navController.navigate("settings") },
                    onAniListConnect = onAniListConnect,
                    onMediaClick = { type, id -> navController.navigate("details/$type/$id") },
                    onUserClick = { username -> navController.navigate("profile/user/${Uri.encode(username)}") },
                )
            }
            composable(
                route = "profile/user/{username}",
                arguments = listOf(navArgument("username") { type = NavType.StringType }),
            ) { entry ->
                ProfileScreen(
                    targetUsername = entry.arguments?.getString("username"),
                    onMediaClick = { type, id -> navController.navigate("details/$type/$id") },
                    onUserClick = { username -> navController.navigate("profile/user/${Uri.encode(username)}") },
                    onBack = { navController.popBackStack() },
                )
            }
            composable("private") {
                PrivateScreen(
                    onBack = { navController.popBackStack() },
                    onMediaClick = { type, id -> navController.navigate("details/$type/$id") },
                )
            }
            composable("settings") {
                SettingsScreen(
                    settings = appearanceSettings,
                    onSettingsChange = onAppearanceSettingsChange,
                    onBack = { navController.popBackStack() },
                    onPrivateClick = { navController.navigate("private") },
                )
            }
        }
    }
}
