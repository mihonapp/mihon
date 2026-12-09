package com.anisync.android.integration

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DynamicFeed
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.anisync.android.data.AppSettings
import com.anisync.android.data.WhatsNewStore
import com.anisync.android.data.network.RateLimitMonitor
import com.anisync.android.domain.LinkPreviewProvider
import com.anisync.android.presentation.components.LocalWhatsNew
import com.anisync.android.presentation.components.alert.ProvideToastManager
import com.anisync.android.presentation.components.alert.RateLimitNotice
import com.anisync.android.presentation.components.alert.LocalRateLimitMonitor
import com.anisync.android.presentation.components.alert.ToastManager
import com.anisync.android.presentation.components.alert.TopToastHost
import com.anisync.android.presentation.navigation.AniSyncNavHost
import com.anisync.android.presentation.navigation.Feed
import com.anisync.android.presentation.navigation.Forum
import com.anisync.android.presentation.navigation.MediaDetails
import com.anisync.android.presentation.navigation.navigateSafely
import com.anisync.android.presentation.util.LocalAdaptiveInfo
import com.anisync.android.presentation.util.LocalAppSettings
import com.anisync.android.presentation.util.LocalMainNavBarInset
import com.anisync.android.presentation.util.LocalTitleLanguage
import com.anisync.android.presentation.util.rememberAdaptiveInfo
import com.anisync.android.presentation.util.LocalLinkPreviewProvider
import com.anisync.android.ui.theme.AppTheme

/**
 * AniSync social experience hosted inside Ryko's existing Feed tab.
 *
 * The AniSync navigation graph remains intact inside this surface, so opening activity details,
 * forum threads, comments and other users' profiles continues through the original destinations.
 * Ryko's outer Home / Feed / Library / News / Profile navigation is not replaced.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RykoSocialScreen(
    appSettings: AppSettings,
    toastManager: ToastManager,
    whatsNewStore: WhatsNewStore,
    rateLimitMonitor: RateLimitMonitor,
    linkPreviewProvider: LinkPreviewProvider,
    sessionReady: Boolean,
    sessionAvailable: Boolean,
    onConnectAniList: () -> Unit,
    showTabs: Boolean = true,
    initialTab: Int = 0,
    initialDestination: Any? = null,
) {
    val navController = rememberNavController()
    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    val currentEntry by navController.currentBackStackEntryAsState()
    LaunchedEffect(initialTab, initialDestination) {
        val destination = initialDestination ?: if (initialTab == 1) Forum else Feed
        navController.navigate(destination) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(currentEntry) {
        val destination = currentEntry?.destination ?: return@LaunchedEffect
        if (destination.hasRoute(Feed::class)) selectedTab = 0
        if (destination.hasRoute(Forum::class)) selectedTab = 1
    }

    AppTheme {
        CompositionLocalProvider(
            LocalAdaptiveInfo provides rememberAdaptiveInfo(),
            LocalAppSettings provides appSettings,
            LocalWhatsNew provides whatsNewStore,
            LocalMainNavBarInset provides 0.dp,
            LocalLinkPreviewProvider provides linkPreviewProvider,
            LocalRateLimitMonitor provides rateLimitMonitor,
            LocalTitleLanguage provides appSettings.titleLanguage.value,
        ) {
            ProvideToastManager(toastManager = toastManager) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    if (sessionReady && sessionAvailable) {
                        if (showTabs) TabRow(selectedTabIndex = selectedTab) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = {
                                    selectedTab = 0
                                    navController.navigate(Feed) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(Icons.Filled.DynamicFeed, contentDescription = null) },
                                text = { Text("Feed") },
                            )
                            Tab(
                                selected = selectedTab == 1,
                                onClick = {
                                    selectedTab = 1
                                    navController.navigate(Forum) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(Icons.Filled.Forum, contentDescription = null) },
                                text = { Text("Forum") },
                            )
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            AniSyncNavHost(
                                navController = navController,
                                startDestination = Feed,
                                modifier = Modifier.fillMaxSize(),
                                onMediaClick = { mediaId, source ->
                                    navController.navigateSafely(MediaDetails(mediaId, source))
                                },
                            )
                            TopToastHost(toastManager = toastManager)
                        }
                        RateLimitNotice(monitor = rateLimitMonitor, toastManager = toastManager)
                    } else {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!sessionReady) {
                                CircularProgressIndicator()
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "Connect AniList to use the social feed and forum.",
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Button(
                                        onClick = onConnectAniList,
                                        modifier = Modifier.padding(top = 16.dp),
                                    ) {
                                        Text("Connect AniList")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


/**
 * Hosts AniSync's original thread-detail destination in its complete navigation and composition
 * environment. This keeps the upstream screen, ViewModel, repository, rich text, comment tree,
 * sorting, pagination and edit/reply actions intact inside Ryko.
 */
@Composable
fun RykoSocialThreadScreen(
    threadId: Int,
    appSettings: AppSettings,
    toastManager: ToastManager,
    whatsNewStore: WhatsNewStore,
    rateLimitMonitor: RateLimitMonitor,
    linkPreviewProvider: LinkPreviewProvider,
    sessionReady: Boolean,
    sessionAvailable: Boolean,
    onBack: () -> Unit,
    onConnectAniList: () -> Unit,
) {
    val navController = rememberNavController()
    AppTheme {
        CompositionLocalProvider(
            LocalAdaptiveInfo provides rememberAdaptiveInfo(),
            LocalAppSettings provides appSettings,
            LocalWhatsNew provides whatsNewStore,
            LocalMainNavBarInset provides 0.dp,
            LocalLinkPreviewProvider provides linkPreviewProvider,
            LocalRateLimitMonitor provides rateLimitMonitor,
            LocalTitleLanguage provides appSettings.titleLanguage.value,
        ) {
            ProvideToastManager(toastManager = toastManager) {
                if (sessionReady && sessionAvailable) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        AniSyncNavHost(
                            navController = navController,
                            startDestination = Feed,
                            modifier = Modifier.fillMaxSize(),
                            onMediaClick = { mediaId, source ->
                                navController.navigateSafely(MediaDetails(mediaId, source))
                            },
                        )
                        // Keep a real previous entry so AniSync's original back action works.
                        LaunchedEffect(navController, threadId) {
                            navController.navigate(
                                com.anisync.android.presentation.navigation.ForumThreadDetail(
                                    threadId = threadId
                                )
                            )
                        }
                        TopToastHost(toastManager = toastManager)
                    }
                    RateLimitNotice(monitor = rateLimitMonitor, toastManager = toastManager)
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!sessionReady) {
                            CircularProgressIndicator()
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Connect AniList to view this discussion.",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Button(
                                    onClick = onConnectAniList,
                                    modifier = Modifier.padding(top = 16.dp),
                                ) {
                                    Text("Connect AniList")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
