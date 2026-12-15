package eu.kanade.tachiyomi.ui.home

import androidx.compose.runtime.Composable

@Composable
fun BunkoHome(onLibrary: () -> Unit, onHistory: () -> Unit, onBrowse: () -> Unit) {
    BunkoDashboard(
        onLibrary = onLibrary,
        onHistory = onHistory,
        onUpdates = onBrowse,
        onBrowse = onBrowse,
    )
}
