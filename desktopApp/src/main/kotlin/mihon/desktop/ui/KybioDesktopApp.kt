package mihon.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import kotlinx.coroutines.launch
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.browse.BrowseScreen
import mihon.desktop.ui.browse.GlobalSearchScreen
import mihon.desktop.ui.browse.SourceBrowseScreen
import mihon.desktop.ui.genre.GenreBrowseScreen
import mihon.desktop.ui.history.HistoryScreen
import mihon.desktop.ui.home.HomeScreen
import mihon.desktop.ui.library.LibraryScreen
import mihon.desktop.ui.manga.MangaDetailScreen
import mihon.desktop.ui.reader.ReaderScreen
import mihon.desktop.ui.settings.SettingsScreen
import mihon.desktop.ui.theme.DESKTOP_DARK_THEME_KEY
import mihon.desktop.ui.theme.KybioTheme
import mihon.desktop.ui.updates.UpdatesScreen
import mihon.desktop.ui.util.FileDialogs
import mihon.domain.discover.HomeRecommendationsState

enum class MainTab(
    val label: String,
    val icon: ImageVector,
) {
    Home("Início", Icons.Default.Home),
    Library("Biblioteca", Icons.AutoMirrored.Filled.LibraryBooks),
    Updates("Atualizações", Icons.Default.Notifications),
    History("Histórico", Icons.Default.History),
    Browse("Navegar", Icons.Default.Explore),
    Settings("Ajustes", Icons.Default.Tune),
}

data class PipReaderSession(
    val mangaId: Long,
    val chapterId: Long,
    val pageIndex: Int = 0,
)

sealed interface OverlayRoute {
    data class MangaDetail(val mangaId: Long) : OverlayRoute
    data class SourceBrowse(val sourceId: Long) : OverlayRoute
    data class GlobalSearch(val query: String) : OverlayRoute
    data class GenreBrowse(val genre: String) : OverlayRoute
    data class Reader(val mangaId: Long, val chapterId: Long, val initialPage: Int? = null) : OverlayRoute
}

private data class CloudflareChallengeRequest(
    val url: String,
    val onRetry: () -> Unit,
)

@Composable
fun KybioDesktopApp(
    container: DesktopAppContainer,
    redockRequest: PipReaderSession? = null,
    onConsumeRedockRequest: () -> Unit = {},
    onDetachToPip: (PipReaderSession) -> Unit = {},
) {
    setSingletonImageLoaderFactory { context ->
        ImageLoader.Builder(context)
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = { container.networkHelper.client },
                    ),
                )
            }
            .build()
    }

    val darkThemePref = remember(container) {
        container.preferenceStore.getBoolean(DESKTOP_DARK_THEME_KEY, true)
    }
    val darkTheme by darkThemePref.changes().collectAsState(initial = darkThemePref.get())

    var currentTab by remember { mutableStateOf(MainTab.Home) }
    var browseInitialTab by remember { mutableIntStateOf(0) }
    var homeSelectedMangaId by remember { mutableStateOf<Long?>(null) }
    val backStack = remember { mutableStateListOf<OverlayRoute>() }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var cloudflareRequest by remember { mutableStateOf<CloudflareChallengeRequest?>(null) }
    val homeRecommendations =
        remember(container) { HomeRecommendationsState(container.networkHelper.client, container.json, scope) }

    fun showMessage(message: String) {
        scope.launch {
            snackbarHostState.showSnackbar(message)
        }
    }

    fun pushRoute(route: OverlayRoute) {
        backStack.add(route)
    }

    fun popRoute() {
        if (backStack.isNotEmpty()) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun requestCloudflare(url: String, onRetry: () -> Unit) {
        cloudflareRequest = CloudflareChallengeRequest(url = url, onRetry = onRetry)
    }

    KybioTheme(darkTheme = darkTheme) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            ) { padding ->
                val activeOverlay = backStack.lastOrNull()
                LaunchedEffect(redockRequest) {
                    val req = redockRequest ?: return@LaunchedEffect
                    if (backStack.lastOrNull() is OverlayRoute.Reader) {
                        backStack.removeAt(backStack.lastIndex)
                    }
                    backStack.add(
                        OverlayRoute.Reader(
                            mangaId = req.mangaId,
                            chapterId = req.chapterId,
                            initialPage = req.pageIndex,
                        ),
                    )
                    onConsumeRedockRequest()
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    if (activeOverlay != null) {
                        when (activeOverlay) {
                            is OverlayRoute.MangaDetail -> MangaDetailScreen(
                                container = container,
                                openedMangaId = activeOverlay.mangaId,
                                onBack = ::popRoute,
                                onOpenGenre = { genre -> pushRoute(OverlayRoute.GenreBrowse(genre)) },
                                onOpenChapter = { mangaId, chapterId ->
                                    pushRoute(OverlayRoute.Reader(mangaId, chapterId))
                                },
                                onShowMessage = ::showMessage,
                                onCloudflareChallenge = ::requestCloudflare,
                            )

                            is OverlayRoute.SourceBrowse -> SourceBrowseScreen(
                                container = container,
                                sourceId = activeOverlay.sourceId,
                                onBack = ::popRoute,
                                onOpenManga = { mangaId ->
                                    pushRoute(OverlayRoute.MangaDetail(mangaId))
                                },
                                onShowMessage = ::showMessage,
                                onCloudflareChallenge = ::requestCloudflare,
                            )

                            is OverlayRoute.GlobalSearch -> GlobalSearchScreen(
                                container = container,
                                initialQuery = activeOverlay.query,
                                onBack = ::popRoute,
                                onOpenManga = { mangaId ->
                                    pushRoute(OverlayRoute.MangaDetail(mangaId))
                                },
                                onOpenSource = { sourceId ->
                                    pushRoute(OverlayRoute.SourceBrowse(sourceId))
                                },
                                onBrowseRepositories = {
                                    backStack.clear()
                                    currentTab = MainTab.Browse
                                    browseInitialTab = 1
                                },
                                onShowMessage = ::showMessage,
                                onCloudflareChallenge = ::requestCloudflare,
                            )

                            is OverlayRoute.GenreBrowse -> GenreBrowseScreen(
                                container = container,
                                genre = activeOverlay.genre,
                                onBack = ::popRoute,
                                onOpenManga = { mangaId ->
                                    pushRoute(OverlayRoute.MangaDetail(mangaId))
                                },
                                onShowMessage = ::showMessage,
                                onCloudflareChallenge = ::requestCloudflare,
                            )

                            is OverlayRoute.Reader -> ReaderScreen(
                                container = container,
                                mangaId = activeOverlay.mangaId,
                                chapterId = activeOverlay.chapterId,
                                initialPageOverride = activeOverlay.initialPage,
                                isPipMode = false,
                                onTogglePipMode = { mangaId, chapterId, pageIndex ->
                                    onDetachToPip(
                                        PipReaderSession(
                                            mangaId = mangaId,
                                            chapterId = chapterId,
                                            pageIndex = pageIndex,
                                        ),
                                    )
                                    popRoute()
                                },
                                onBack = ::popRoute,
                                onCloudflareChallenge = ::requestCloudflare,
                            )
                        }
                    } else {
                        val topBar = @Composable {
                            TopNavBar(
                                currentTab = currentTab,
                                onSelectTab = { currentTab = it },
                                onSearch = { query -> pushRoute(OverlayRoute.GlobalSearch(query)) },
                            )
                        }
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Home draws the bar itself, so its cover color reaches behind it.
                            if (currentTab != MainTab.Home) topBar()

                            when (currentTab) {
                                MainTab.Home -> HomeScreen(
                                    container = container,
                                    selectedMangaId = homeSelectedMangaId,
                                    onSelectManga = { homeSelectedMangaId = it },
                                    onOpenManga = { mangaId ->
                                        pushRoute(OverlayRoute.MangaDetail(mangaId))
                                    },
                                    onOpenChapter = { mangaId, chapterId ->
                                        pushRoute(OverlayRoute.Reader(mangaId, chapterId))
                                    },
                                    onBrowse = { currentTab = MainTab.Browse },
                                    onGlobalSearch = { query ->
                                        pushRoute(OverlayRoute.GlobalSearch(query))
                                    },
                                    onOpenGenre = { genre -> pushRoute(OverlayRoute.GenreBrowse(genre)) },
                                    onShowMessage = ::showMessage,
                                    recommendations = homeRecommendations,
                                    topBar = topBar,
                                )

                                MainTab.Library -> LibraryScreen(
                                    container = container,
                                    onOpenManga = { mangaId ->
                                        pushRoute(OverlayRoute.MangaDetail(mangaId))
                                    },
                                )

                                MainTab.Updates -> UpdatesScreen(
                                    container = container,
                                    onOpenManga = { mangaId ->
                                        pushRoute(OverlayRoute.MangaDetail(mangaId))
                                    },
                                    onOpenChapter = { mangaId, chapterId ->
                                        pushRoute(OverlayRoute.Reader(mangaId, chapterId))
                                    },
                                    onShowMessage = ::showMessage,
                                    onCloudflareChallenge = ::requestCloudflare,
                                )

                                MainTab.History -> HistoryScreen(
                                    container = container,
                                    onOpenManga = { mangaId ->
                                        pushRoute(OverlayRoute.MangaDetail(mangaId))
                                    },
                                    onContinueReading = { mangaId, chapterId ->
                                        pushRoute(OverlayRoute.Reader(mangaId, chapterId))
                                    },
                                    onShowMessage = ::showMessage,
                                )

                                MainTab.Browse -> BrowseScreen(
                                    container = container,
                                    initialTab = browseInitialTab,
                                    onOpenSource = { sourceId ->
                                        pushRoute(OverlayRoute.SourceBrowse(sourceId))
                                    },
                                    onGlobalSearch = { query ->
                                        pushRoute(OverlayRoute.GlobalSearch(query))
                                    },
                                    onShowMessage = ::showMessage,
                                )

                                MainTab.Settings -> SettingsScreen(
                                    container = container,
                                    darkTheme = darkTheme,
                                    onDarkThemeChange = { enabled ->
                                        darkThemePref.set(enabled)
                                    },
                                    onShowMessage = ::showMessage,
                                )
                            }
                        }
                    }
                }
            }

            cloudflareRequest?.let { request ->
                CloudflareChallengeDialog(
                    container = container,
                    request = request,
                    onDismiss = { cloudflareRequest = null },
                    onShowMessage = ::showMessage,
                )
            }
        }
    }
}

@Composable
private fun CloudflareChallengeDialog(
    container: DesktopAppContainer,
    request: CloudflareChallengeRequest,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    var cookieInput by remember(request.url) { mutableStateOf("") }
    var userAgentInput by remember(request.url) {
        mutableStateOf(container.networkPreferences.defaultUserAgent.get())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Desafio Cloudflare detectado") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Esta fonte exigiu verificação Cloudflare em:\n${request.url}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedButton(
                    onClick = {
                        if (!FileDialogs.openInSystemBrowser(request.url)) {
                            onShowMessage("Não foi possível abrir o navegador do sistema")
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInBrowser,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Abrir no Navegador")
                }

                OutlinedTextField(
                    value = cookieInput,
                    onValueChange = { cookieInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Cookie (ex.: cf_clearance=...)") },
                )

                OutlinedTextField(
                    value = userAgentInput,
                    onValueChange = { userAgentInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("User-Agent (opcional)") },
                )
            }
        },
        confirmButton = {
            Button(
                enabled = cookieInput.isNotBlank(),
                onClick = {
                    val saved = container.cookieJar.addCookie(request.url, cookieInput.trim())
                    if (userAgentInput.isNotBlank()) {
                        container.networkPreferences.defaultUserAgent.set(userAgentInput.trim())
                    }
                    if (saved) {
                        onDismiss()
                        request.onRetry()
                    } else {
                        onShowMessage("Cookie inválido. Use o formato nome=valor (ex.: cf_clearance=...)")
                    }
                },
            ) {
                Text("Salvar Cookie e Tentar Novamente")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        },
    )
}
