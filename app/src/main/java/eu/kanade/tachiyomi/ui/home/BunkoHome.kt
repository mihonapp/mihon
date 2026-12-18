package eu.kanade.tachiyomi.ui.home

import androidx.compose.runtime.Composable

@Composable
fun BunkoHome(onLibrary: () -> Unit, onHistory: () -> Unit, onBrowse: () -> Unit) {
    FolioDashboard(
        onExtensions = onBrowse,
        onLibrary = onLibrary,
        onHistory = onHistory,
        onUpdates = onBrowse,
        onBrowse = onBrowse,
    )
}
