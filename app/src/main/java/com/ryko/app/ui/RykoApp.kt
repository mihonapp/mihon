package com.ryko.app.ui

import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ryko.app.ui.screens.BrowseScreen
import com.ryko.app.ui.screens.HomeScreen
import com.ryko.app.ui.screens.MediaDetailsScreen
import com.ryko.app.ui.screens.PlaceholderScreen

private data class Destination(
    val route: String,
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

@Composable
fun RykoApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val destinations = listOf(
        Destination("home", "Home", Icons.Filled.Home),
        Destination("browse", "Browse", Icons.Filled.Explore),
        Destination("library", "Library", Icons.Filled.Bookmarks),
        Destination("news", "News", Icons.Filled.Newspaper),
        Destination("profile", "Profile", Icons.Filled.Person),
    )

    Scaffold(
        bottomBar = {
            NavigationBar {
                destinations.forEach { destination ->
                    val selected = currentDestination?.hierarchy?.any {
                        it.route?.startsWith(destination.route) == true
                    } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            val route = if (destination.route == "browse") "browse?focus=false" else destination.route
                            navController.navigate(route) {
                                popUpTo(navController.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(destination.icon, contentDescription = destination.label) },
                        label = { Text(destination.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(innerPadding),
        ) {
            composable("home") {
                HomeScreen(
                    onSearchClick = {
                        navController.navigate("browse?focus=true") { launchSingleTop = true }
                    },
                    onOpenDetails = { navController.navigate("details/anime/preview") },
                )
            }
            composable(
                route = "browse?focus={focus}",
                arguments = listOf(navArgument("focus") {
                    type = NavType.BoolType
                    defaultValue = false
                }),
            ) { entry ->
                BrowseScreen(focusSearch = entry.arguments?.getBoolean("focus") == true)
            }
            composable("details/{mediaType}/{mediaId}") { entry ->
                val mediaType = entry.arguments?.getString("mediaType") ?: "anime"
                val mediaId = entry.arguments?.getString("mediaId") ?: "preview"
                MediaDetailsScreen(
                    title = if (mediaId == "preview") "Your next favourite story" else mediaId,
                    mediaType = mediaType,
                    onBack = { navController.popBackStack() },
                )
            }
            composable("library") { PlaceholderScreen("Library", "Your anime and manga collection will live here.") }
            composable("news") { PlaceholderScreen("News", "Anime and manga news will appear here.") }
            composable("profile") { PlaceholderScreen("Profile", "Connect your AniList account in a later step.") }
        }
    }
}
