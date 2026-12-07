package mihon.desktop.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CenterFocusWeak
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import mihon.desktop.DesktopAppContainer
import mihon.desktop.ui.components.DesktopVerticalScrollbar
import mihon.desktop.ui.components.readerDarkScrollbarStyle
import mihon.desktop.ui.util.findCloudflareChallenge
import kotlin.math.roundToInt

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 4f
private const val ZOOM_STEP = 0.25f

private val READER_CANVAS_BG = Color(0xFF101014)
private val READER_HUD_BG = Color(0xD916161C)
private val READER_HUD_TEXT = Color(0xFFF3F3F7)
private val READER_HUD_SUBTEXT = Color(0xFFB4B4C2)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ReaderScreen(
    container: DesktopAppContainer,
    mangaId: Long,
    chapterId: Long,
    initialPageOverride: Int? = null,
    isPipMode: Boolean = false,
    isPipControlsVisible: Boolean = true,
    onTogglePipMode: (mangaId: Long, chapterId: Long, pageIndex: Int) -> Unit = { _, _, _ -> },
    onBack: () -> Unit,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit = { _, _ -> },
) {
    val readerModePref = remember(container) { ReaderMode.preference(container.preferenceStore) }
    val readerModeName by readerModePref.changes().collectAsState(initial = readerModePref.get())
    val readerMode = remember(readerModeName) { ReaderMode.fromName(readerModeName) }

    var activeChapterId by remember(mangaId, chapterId) { mutableStateOf(chapterId) }
    var chapterRetryToken by remember { mutableIntStateOf(0) }
    var sessionContext by remember(mangaId, activeChapterId) { mutableStateOf<ReaderSessionContext?>(null) }
    var pages by remember(mangaId, activeChapterId) { mutableStateOf<List<ReaderPage>>(emptyList()) }
    var currentPageIndex by remember(mangaId, activeChapterId) { mutableIntStateOf(0) }
    var isLoadingChapter by remember(mangaId, activeChapterId) { mutableStateOf(true) }
    var chapterError by remember(mangaId, activeChapterId) { mutableStateOf<String?>(null) }

    var showHud by remember { mutableStateOf(true) }
    var zoomScale by remember(mangaId, activeChapterId) { mutableFloatStateOf(MIN_ZOOM) }
    var panOffset by remember(mangaId, activeChapterId) { mutableStateOf(Offset.Zero) }

    var pageLoader by remember { mutableStateOf<ReaderPageLoader?>(null) }
    var progressTracker by remember { mutableStateOf<ReaderProgressTracker?>(null) }

    val webtoonListState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()

    DisposableEffect(pageLoader) {
        val current = pageLoader
        onDispose {
            current?.close()
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    LaunchedEffect(isPipMode) {
        if (isPipMode) {
            showHud = false
        }
    }

    LaunchedEffect(mangaId, activeChapterId, chapterRetryToken) {
        isLoadingChapter = true
        chapterError = null
        pages = emptyList()
        zoomScale = MIN_ZOOM
        panOffset = Offset.Zero

        val previousLoader = pageLoader
        pageLoader = null
        previousLoader?.close()

        try {
            val tracker = ReaderProgressTracker(
                container = container,
                mangaId = mangaId,
                chapterId = activeChapterId,
            )
            val context = tracker.loadContext()
            progressTracker = tracker
            sessionContext = context

            val loader = ReaderPageLoader(
                container = container,
                manga = context.manga,
                chapter = context.chapter,
            )
            pageLoader = loader

            val loadedPages = loader.loadPageList()
            pages = loadedPages

            val initialPage = if (loadedPages.isEmpty()) {
                0
            } else if (initialPageOverride != null && activeChapterId == chapterId) {
                initialPageOverride.coerceIn(0, loadedPages.lastIndex)
            } else if (context.chapter.read) {
                0
            } else {
                context.chapter.lastPageRead.coerceIn(0, loadedPages.lastIndex)
            }
            currentPageIndex = initialPage
            if (readerMode == ReaderMode.Webtoon && loadedPages.isNotEmpty()) {
                webtoonListState.scrollToItem(initialPage)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val challenge = e.findCloudflareChallenge()
            if (challenge != null) {
                chapterError = "Verificação Cloudflare necessária para abrir este capítulo."
                onCloudflareChallenge(challenge.url) {
                    chapterRetryToken++
                }
            } else {
                chapterError = e.message ?: "Não foi possível carregar o capítulo."
            }
        } finally {
            isLoadingChapter = false
        }
    }

    // Persist reading progress and prefetch neighboring pages whenever the active page changes.
    LaunchedEffect(activeChapterId, currentPageIndex, pages.size, pageLoader) {
        val loader = pageLoader ?: return@LaunchedEffect
        val tracker = progressTracker ?: return@LaunchedEffect
        if (pages.isEmpty()) return@LaunchedEffect

        val validIndex = currentPageIndex.coerceIn(0, pages.lastIndex)
        loader.prefetch(this, validIndex)
        try {
            tracker.onPageChanged(validIndex, pages.size)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Keep reading uninterrupted even if a background DB write fails.
        }
    }

    // Sync first visible Webtoon item back to currentPageIndex.
    LaunchedEffect(readerMode, webtoonListState, pages.size) {
        if (readerMode != ReaderMode.Webtoon || pages.isEmpty()) return@LaunchedEffect
        snapshotFlow { webtoonListState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { visibleIndex ->
                val clamped = visibleIndex.coerceIn(0, pages.lastIndex)
                if (clamped != currentPageIndex) {
                    currentPageIndex = clamped
                }
            }
    }

    fun goToPage(targetIndex: Int) {
        if (pages.isEmpty()) return
        val clamped = targetIndex.coerceIn(0, pages.lastIndex)
        currentPageIndex = clamped
        panOffset = Offset.Zero
        if (readerMode == ReaderMode.Webtoon) {
            scope.launch {
                webtoonListState.scrollToItem(clamped)
            }
        }
    }

    fun nextPage() {
        if (pages.isEmpty()) return
        if (currentPageIndex < pages.lastIndex) {
            goToPage(currentPageIndex + 1)
        } else {
            sessionContext?.nextChapter?.let { next ->
                activeChapterId = next.id
            }
        }
    }

    fun previousPage() {
        if (pages.isEmpty()) return
        if (currentPageIndex > 0) {
            goToPage(currentPageIndex - 1)
        } else {
            sessionContext?.previousChapter?.let { prev ->
                activeChapterId = prev.id
            }
        }
    }

    fun updateZoom(newScale: Float) {
        val clamped = newScale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        zoomScale = clamped
        if (clamped <= MIN_ZOOM) {
            panOffset = Offset.Zero
        }
    }

    fun resetZoom() {
        zoomScale = MIN_ZOOM
        panOffset = Offset.Zero
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(READER_CANVAS_BG)
            .focusRequester(focusRequester)
            .focusable()
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val allowWheelZoom = (isPipMode && readerMode != ReaderMode.Webtoon) ||
                    event.keyboardModifiers.isCtrlPressed
                if (!allowWheelZoom) return@onPointerEvent
                val scrollY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                if (scrollY != 0f) {
                    val delta = if (scrollY < 0f) ZOOM_STEP else -ZOOM_STEP
                    updateZoom(zoomScale + delta)
                    event.changes.forEach { it.consume() }
                }
            }
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> {
                        onBack()
                        true
                    }

                    Key.H -> {
                        if (!isPipMode) {
                            showHud = !showHud
                        }
                        true
                    }

                    Key.P -> {
                        onTogglePipMode(mangaId, activeChapterId, currentPageIndex)
                        true
                    }

                    Key.DirectionRight, Key.D -> {
                        if (readerMode == ReaderMode.PagedRtl) previousPage() else nextPage()
                        true
                    }

                    Key.DirectionLeft, Key.A -> {
                        if (readerMode == ReaderMode.PagedRtl) nextPage() else previousPage()
                        true
                    }

                    Key.Spacebar, Key.PageDown -> {
                        nextPage()
                        true
                    }

                    Key.PageUp -> {
                        previousPage()
                        true
                    }

                    Key.Equals, Key.Plus, Key.NumPadAdd -> {
                        updateZoom(zoomScale + ZOOM_STEP)
                        true
                    }

                    Key.Minus, Key.NumPadSubtract -> {
                        updateZoom(zoomScale - ZOOM_STEP)
                        true
                    }

                    Key.Zero, Key.NumPad0 -> {
                        resetZoom()
                        true
                    }

                    else -> false
                }
            },
    ) {
        when {
            isLoadingChapter -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(color = READER_HUD_TEXT)
                    Text(
                        text = "Carregando capítulo...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = READER_HUD_SUBTEXT,
                    )
                }
            }

            chapterError != null -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = chapterError.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = READER_HUD_TEXT,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = onBack) {
                            Text("Voltar")
                        }
                        Button(onClick = { chapterRetryToken++ }) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Tentar novamente")
                        }
                    }
                }
            }

            pages.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Nenhuma página encontrada neste capítulo.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = READER_HUD_TEXT,
                    )
                    OutlinedButton(onClick = onBack) {
                        Text("Voltar")
                    }
                }
            }

            readerMode == ReaderMode.Webtoon -> {
                val activeLoader = pageLoader
                if (activeLoader != null) {
                    WebtoonReaderCanvas(
                        pages = pages,
                        loader = activeLoader,
                        listState = webtoonListState,
                        zoomScale = zoomScale,
                        onToggleHud = {
                            focusRequester.requestFocus()
                            showHud = !showHud
                        },
                        onDoubleTapZoom = {
                            focusRequester.requestFocus()
                            updateZoom(if (zoomScale > 1.05f) MIN_ZOOM else 2f)
                        },
                        onCloudflareChallenge = onCloudflareChallenge,
                    )
                }
            }

            else -> {
                val activeLoader = pageLoader
                if (activeLoader != null) {
                    PagedReaderCanvas(
                        loader = activeLoader,
                        pageIndex = currentPageIndex.coerceIn(0, pages.lastIndex),
                        readerMode = readerMode,
                        zoomScale = zoomScale,
                        panOffset = panOffset,
                        onPanChange = { delta, viewport ->
                            if (zoomScale > MIN_ZOOM) {
                                val maxX = (viewport.width * (zoomScale - 1f)) / 2f
                                val maxY = (viewport.height * (zoomScale - 1f)) / 2f
                                panOffset = Offset(
                                    x = (panOffset.x + delta.x).coerceIn(-maxX, maxX),
                                    y = (panOffset.y + delta.y).coerceIn(-maxY, maxY),
                                )
                            }
                        },
                        onTapLeft = {
                            focusRequester.requestFocus()
                            if (readerMode == ReaderMode.PagedRtl) nextPage() else previousPage()
                        },
                        onTapRight = {
                            focusRequester.requestFocus()
                            if (readerMode == ReaderMode.PagedRtl) previousPage() else nextPage()
                        },
                        onTapCenter = {
                            focusRequester.requestFocus()
                            showHud = !showHud
                        },
                        onDoubleTap = {
                            focusRequester.requestFocus()
                            updateZoom(if (zoomScale > 1.05f) MIN_ZOOM else 2f)
                        },
                        onCloudflareChallenge = onCloudflareChallenge,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showHud && !isPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            ReaderTopHud(
                mangaTitle = sessionContext?.manga?.title ?: "Leitor",
                chapterName = sessionContext?.chapter?.name.orEmpty(),
                readerMode = readerMode,
                zoomScale = zoomScale,
                hasPreviousChapter = sessionContext?.previousChapter != null,
                hasNextChapter = sessionContext?.nextChapter != null,
                onBack = onBack,
                onTogglePipMode = {
                    onTogglePipMode(mangaId, activeChapterId, currentPageIndex)
                    focusRequester.requestFocus()
                },
                onSelectMode = { mode ->
                    readerModePref.set(mode.name)
                    resetZoom()
                    if (mode == ReaderMode.Webtoon && pages.isNotEmpty()) {
                        scope.launch {
                            webtoonListState.scrollToItem(currentPageIndex.coerceIn(0, pages.lastIndex))
                        }
                    }
                    focusRequester.requestFocus()
                },
                onZoomOut = {
                    updateZoom(zoomScale - ZOOM_STEP)
                    focusRequester.requestFocus()
                },
                onZoomIn = {
                    updateZoom(zoomScale + ZOOM_STEP)
                    focusRequester.requestFocus()
                },
                onResetZoom = {
                    resetZoom()
                    focusRequester.requestFocus()
                },
                onPreviousChapter = {
                    sessionContext?.previousChapter?.let { activeChapterId = it.id }
                    focusRequester.requestFocus()
                },
                onNextChapter = {
                    sessionContext?.nextChapter?.let { activeChapterId = it.id }
                    focusRequester.requestFocus()
                },
            )
        }

        AnimatedVisibility(
            visible = showHud && !isPipMode && pages.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderBottomHud(
                currentPageIndex = currentPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
                totalPages = pages.size,
                readerMode = readerMode,
                onSeekToPage = { page ->
                    goToPage(page)
                    focusRequester.requestFocus()
                },
            )
        }

        AnimatedVisibility(
            visible = isPipMode && isPipControlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
        ) {
            PipFloatingControls(
                currentPageIndex = currentPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
                totalPages = pages.size,
                onPreviousPage = {
                    previousPage()
                    focusRequester.requestFocus()
                },
                onNextPage = {
                    nextPage()
                    focusRequester.requestFocus()
                },
                onFitToWindow = {
                    resetZoom()
                    focusRequester.requestFocus()
                },
                onExitPip = {
                    onTogglePipMode(mangaId, activeChapterId, currentPageIndex)
                },
                onClosePip = onBack,
            )
        }
    }
}

@Composable
private fun PagedReaderCanvas(
    loader: ReaderPageLoader,
    pageIndex: Int,
    readerMode: ReaderMode,
    zoomScale: Float,
    panOffset: Offset,
    onPanChange: (delta: Offset, viewport: IntSize) -> Unit,
    onTapLeft: () -> Unit,
    onTapRight: () -> Unit,
    onTapCenter: () -> Unit,
    onDoubleTap: () -> Unit,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit,
) {
    var bitmap by remember(loader, pageIndex) { mutableStateOf<ImageBitmap?>(null) }
    var isLoading by remember(loader, pageIndex) { mutableStateOf(true) }
    var errorMessage by remember(loader, pageIndex) { mutableStateOf<String?>(null) }
    var pageRetryToken by remember(loader, pageIndex) { mutableIntStateOf(0) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(loader, pageIndex, pageRetryToken) {
        isLoading = true
        errorMessage = null
        bitmap = null
        try {
            bitmap = loader.loadPageBitmap(pageIndex)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val challenge = e.findCloudflareChallenge()
            if (challenge != null) {
                errorMessage = "Desafio Cloudflare ao baixar a página ${pageIndex + 1}."
                onCloudflareChallenge(challenge.url) {
                    pageRetryToken++
                }
            } else {
                errorMessage = e.message ?: "Erro ao carregar a página ${pageIndex + 1}."
            }
        } finally {
            isLoading = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { viewportSize = it }
            .pointerInput(readerMode, viewportSize) {
                detectTapGestures(
                    onDoubleTap = { onDoubleTap() },
                    onTap = { tapOffset ->
                        val width = viewportSize.width.toFloat().coerceAtLeast(1f)
                        when {
                            tapOffset.x < width * 0.30f -> onTapLeft()
                            tapOffset.x > width * 0.70f -> onTapRight()
                            else -> onTapCenter()
                        }
                    },
                )
            }
            .pointerInput(zoomScale, viewportSize) {
                if (zoomScale > MIN_ZOOM) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        onPanChange(dragAmount, viewportSize)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoading -> {
                CircularProgressIndicator(color = READER_HUD_TEXT)
            }

            errorMessage != null -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = READER_HUD_TEXT,
                    )
                    Button(onClick = { pageRetryToken++ }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Tentar novamente")
                    }
                }
            }

            bitmap != null -> {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = "Página ${pageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        },
                )
            }
        }
    }
}

@Composable
private fun WebtoonReaderCanvas(
    pages: List<ReaderPage>,
    loader: ReaderPageLoader,
    listState: LazyListState,
    zoomScale: Float,
    onToggleHud: () -> Unit,
    onDoubleTapZoom: () -> Unit,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onToggleHud() },
                        onDoubleTap = { onDoubleTapZoom() },
                    )
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(vertical = 64.dp),
        ) {
            items(
                items = pages,
                key = { it.index },
            ) { page ->
                WebtoonPageItem(
                    loader = loader,
                    page = page,
                    zoomScale = zoomScale,
                    onCloudflareChallenge = onCloudflareChallenge,
                )
            }
        }

        DesktopVerticalScrollbar(
            listState = listState,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(end = 4.dp),
            style = readerDarkScrollbarStyle(),
        )
    }
}

@Composable
private fun WebtoonPageItem(
    loader: ReaderPageLoader,
    page: ReaderPage,
    zoomScale: Float,
    onCloudflareChallenge: (url: String, onRetry: () -> Unit) -> Unit,
) {
    var bitmap by remember(loader, page.index) { mutableStateOf<ImageBitmap?>(null) }
    var isLoading by remember(loader, page.index) { mutableStateOf(true) }
    var errorMessage by remember(loader, page.index) { mutableStateOf<String?>(null) }
    var retryToken by remember(loader, page.index) { mutableIntStateOf(0) }

    LaunchedEffect(loader, page.index, retryToken) {
        isLoading = true
        errorMessage = null
        try {
            bitmap = loader.loadPageBitmap(page.index)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val challenge = e.findCloudflareChallenge()
            if (challenge != null) {
                errorMessage = "Desafio Cloudflare na página ${page.index + 1}."
                onCloudflareChallenge(challenge.url) {
                    retryToken++
                }
            } else {
                errorMessage = e.message ?: "Erro ao carregar página ${page.index + 1}."
            }
        } finally {
            isLoading = false
        }
    }

    val maxPageWidth = (900f * zoomScale).dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = maxPageWidth)
            .heightIn(min = 240.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoading -> {
                CircularProgressIndicator(
                    color = READER_HUD_TEXT,
                    modifier = Modifier.padding(48.dp),
                )
            }

            errorMessage != null -> {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = READER_HUD_TEXT,
                    )
                    OutlinedButton(onClick = { retryToken++ }) {
                        Text("Recarregar página ${page.index + 1}")
                    }
                }
            }

            bitmap != null -> {
                Image(
                    bitmap = bitmap!!,
                    contentDescription = "Página ${page.index + 1}",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = maxPageWidth),
                )
            }
        }
    }
}

@Composable
private fun ReaderTopHud(
    mangaTitle: String,
    chapterName: String,
    readerMode: ReaderMode,
    zoomScale: Float,
    hasPreviousChapter: Boolean,
    hasNextChapter: Boolean,
    onBack: () -> Unit,
    onTogglePipMode: () -> Unit,
    onSelectMode: (ReaderMode) -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onResetZoom: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
) {
    var modeMenuExpanded by remember { mutableStateOf(false) }

    Surface(
        color = READER_HUD_BG,
        contentColor = READER_HUD_TEXT,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Voltar",
                    tint = READER_HUD_TEXT,
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mangaTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = READER_HUD_TEXT,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (chapterName.isNotBlank()) {
                    Text(
                        text = chapterName,
                        style = MaterialTheme.typography.bodySmall,
                        color = READER_HUD_SUBTEXT,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Box {
                TextButton(onClick = { modeMenuExpanded = true }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = READER_HUD_TEXT,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = readerMode.label,
                        color = READER_HUD_TEXT,
                    )
                }
                DropdownMenu(
                    expanded = modeMenuExpanded,
                    onDismissRequest = { modeMenuExpanded = false },
                ) {
                    ReaderMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.label) },
                            onClick = {
                                modeMenuExpanded = false
                                onSelectMode(mode)
                            },
                        )
                    }
                }
            }

            IconButton(
                onClick = onZoomOut,
                enabled = zoomScale > MIN_ZOOM,
            ) {
                Icon(
                    imageVector = Icons.Default.ZoomOut,
                    contentDescription = "Diminuir zoom",
                    tint = if (zoomScale > MIN_ZOOM) READER_HUD_TEXT else READER_HUD_SUBTEXT.copy(alpha = 0.4f),
                )
            }

            TextButton(onClick = onResetZoom) {
                Text(
                    text = "${(zoomScale * 100).roundToInt()}%",
                    color = READER_HUD_TEXT,
                )
            }

            IconButton(
                onClick = onZoomIn,
                enabled = zoomScale < MAX_ZOOM,
            ) {
                Icon(
                    imageVector = Icons.Default.ZoomIn,
                    contentDescription = "Aumentar zoom",
                    tint = if (zoomScale < MAX_ZOOM) READER_HUD_TEXT else READER_HUD_SUBTEXT.copy(alpha = 0.4f),
                )
            }

            if (zoomScale > MIN_ZOOM) {
                IconButton(onClick = onResetZoom) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusWeak,
                        contentDescription = "Redefinir zoom",
                        tint = READER_HUD_TEXT,
                    )
                }
            }

            IconButton(
                onClick = onPreviousChapter,
                enabled = hasPreviousChapter,
            ) {
                Icon(
                    imageVector = Icons.Default.SkipPrevious,
                    contentDescription = "Capítulo anterior",
                    tint = if (hasPreviousChapter) READER_HUD_TEXT else READER_HUD_SUBTEXT.copy(alpha = 0.4f),
                )
            }

            IconButton(
                onClick = onNextChapter,
                enabled = hasNextChapter,
            ) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = "Próximo capítulo",
                    tint = if (hasNextChapter) READER_HUD_TEXT else READER_HUD_SUBTEXT.copy(alpha = 0.4f),
                )
            }

            IconButton(onClick = onTogglePipMode) {
                Icon(
                    imageVector = Icons.Default.PictureInPictureAlt,
                    contentDescription = "Modo Picture-in-Picture (P)",
                    tint = READER_HUD_TEXT,
                )
            }
        }
    }
}

@Composable
private fun PipFloatingControls(
    currentPageIndex: Int,
    totalPages: Int,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onFitToWindow: () -> Unit,
    onExitPip: () -> Unit,
    onClosePip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = READER_HUD_BG,
        contentColor = READER_HUD_TEXT,
        shadowElevation = 4.dp,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (totalPages > 0) {
                Text(
                    text = "${currentPageIndex + 1}/$totalPages",
                    style = MaterialTheme.typography.labelMedium,
                    color = READER_HUD_TEXT,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            IconButton(
                onClick = onPreviousPage,
                enabled = totalPages > 0,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.ChevronLeft,
                    contentDescription = "Página anterior",
                    tint = READER_HUD_TEXT,
                    modifier = Modifier.size(18.dp),
                )
            }

            IconButton(
                onClick = onNextPage,
                enabled = totalPages > 0,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Próxima página",
                    tint = READER_HUD_TEXT,
                    modifier = Modifier.size(18.dp),
                )
            }

            IconButton(
                onClick = onFitToWindow,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.FitScreen,
                    contentDescription = "Ajustar à janela (0)",
                    tint = READER_HUD_TEXT,
                    modifier = Modifier.size(16.dp),
                )
            }

            IconButton(
                onClick = onExitPip,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.CloseFullscreen,
                    contentDescription = "Voltar ao app (P)",
                    tint = READER_HUD_TEXT,
                    modifier = Modifier.size(16.dp),
                )
            }

            IconButton(
                onClick = onClosePip,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Fechar PiP (Esc)",
                    tint = READER_HUD_TEXT,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ReaderBottomHud(
    currentPageIndex: Int,
    totalPages: Int,
    readerMode: ReaderMode,
    onSeekToPage: (Int) -> Unit,
) {
    Surface(
        color = READER_HUD_BG,
        contentColor = READER_HUD_TEXT,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "${currentPageIndex + 1} / $totalPages",
                    style = MaterialTheme.typography.labelLarge,
                    color = READER_HUD_TEXT,
                )

                if (totalPages > 1) {
                    Slider(
                        value = currentPageIndex.toFloat(),
                        onValueChange = { value ->
                            onSeekToPage(value.roundToInt())
                        },
                        valueRange = 0f..(totalPages - 1).toFloat(),
                        steps = (totalPages - 2).coerceAtLeast(0),
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = READER_HUD_SUBTEXT.copy(alpha = 0.35f),
                        ),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Text(
                    text = readerMode.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = READER_HUD_SUBTEXT,
                )
            }

            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Atalhos: ←/→ ou A/D (páginas) • Espaço/PgDn (próxima) • " +
                    "+/-/0 (zoom) • H (ocultar barra) • P (PiP) • Esc (voltar)",
                style = MaterialTheme.typography.labelSmall,
                color = READER_HUD_SUBTEXT,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
