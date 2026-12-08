package mihon.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import mihon.desktop.ui.KybioDesktopApp
import mihon.desktop.ui.PipReaderSession
import mihon.desktop.ui.reader.ReaderScreen
import mihon.desktop.ui.theme.DESKTOP_DARK_THEME_KEY
import mihon.desktop.ui.theme.KybioTheme
import java.awt.Cursor
import javax.imageio.ImageIO

private val DEFAULT_WINDOW_SIZE = DpSize(1280.dp, 820.dp)
private val PIP_WINDOW_SIZE = DpSize(440.dp, 660.dp)
private val PIP_MIN_WIDTH = 260.dp
private val PIP_MAX_WIDTH = 1000.dp
private val PIP_MIN_HEIGHT = 340.dp
private val PIP_MAX_HEIGHT = 1200.dp

private fun loadAppIcon(): BitmapPainter {
    val image = object {}.javaClass.getResourceAsStream("/kybio.png").use { stream -> ImageIO.read(stream) }
    return BitmapPainter(image.toComposeImageBitmap())
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val container = DesktopAppContainer()

    application {
        val mainWindowState = rememberWindowState(
            width = DEFAULT_WINDOW_SIZE.width,
            height = DEFAULT_WINDOW_SIZE.height,
        )
        var pipSession by remember { mutableStateOf<PipReaderSession?>(null) }
        var redockRequest by remember { mutableStateOf<PipReaderSession?>(null) }

        val darkThemePref = remember(container) {
            container.preferenceStore.getBoolean(DESKTOP_DARK_THEME_KEY, true)
        }
        val darkTheme by darkThemePref.changes().collectAsState(initial = darkThemePref.get())
        val appIcon = remember { loadAppIcon() }

        Window(
            onCloseRequest = {
                pipSession = null
                container.close()
                exitApplication()
            },
            title = "Kybio",
            icon = appIcon,
            state = mainWindowState,
        ) {
            KybioDesktopApp(
                container = container,
                redockRequest = redockRequest,
                onConsumeRedockRequest = { redockRequest = null },
                onDetachToPip = { session ->
                    pipSession = session
                },
            )
        }

        val activePip = pipSession
        if (activePip != null) {
            val pipWindowState = rememberWindowState(
                width = PIP_WINDOW_SIZE.width,
                height = PIP_WINDOW_SIZE.height,
            )
            Window(
                onCloseRequest = { pipSession = null },
                title = "Kybio — Leitor PiP",
                icon = appIcon,
                state = pipWindowState,
                undecorated = true,
                alwaysOnTop = true,
            ) {
                var isHovered by remember { mutableStateOf(false) }
                val density = LocalDensity.current

                KybioTheme(darkTheme = darkTheme) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onPointerEvent(PointerEventType.Enter) { isHovered = true }
                            .onPointerEvent(PointerEventType.Exit) { isHovered = false },
                    ) {
                        ReaderScreen(
                            container = container,
                            mangaId = activePip.mangaId,
                            chapterId = activePip.chapterId,
                            initialPageOverride = activePip.pageIndex,
                            isPipMode = true,
                            isPipControlsVisible = isHovered,
                            onTogglePipMode = { mangaId, chapterId, pageIndex ->
                                redockRequest = PipReaderSession(
                                    mangaId = mangaId,
                                    chapterId = chapterId,
                                    pageIndex = pageIndex,
                                )
                                pipSession = null
                            },
                            onBack = { pipSession = null },
                        )

                        // Compact top-left drag handle (visible only on hover) to move the borderless PiP window.
                        WindowDraggableArea(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 8.dp, top = 8.dp)
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR))),
                        ) {
                            AnimatedVisibility(
                                visible = isHovered,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 30.dp, height = 22.dp)
                                        .background(Color(0xA616161C), RoundedCornerShape(11.dp)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DragHandle,
                                        contentDescription = "Mover janela PiP",
                                        tint = Color(0xFFF3F3F7),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }

                        // Bottom-right corner resize handle for the borderless PiP window.
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(18.dp)
                                .pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(Cursor.SE_RESIZE_CURSOR)))
                                .pointerInput(density) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val dxDp = with(density) { dragAmount.x.toDp() }
                                        val dyDp = with(density) { dragAmount.y.toDp() }
                                        val current = pipWindowState.size
                                        pipWindowState.size = DpSize(
                                            width = (current.width + dxDp).coerceIn(PIP_MIN_WIDTH, PIP_MAX_WIDTH),
                                            height = (current.height + dyDp).coerceIn(PIP_MIN_HEIGHT, PIP_MAX_HEIGHT),
                                        )
                                    }
                                },
                        )
                    }
                }
            }
        }
    }
}
