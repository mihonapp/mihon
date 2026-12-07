package mihon.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import mihon.desktop.ui.MihonDesktopApp

private val DEFAULT_WINDOW_SIZE = DpSize(1280.dp, 820.dp)
private val PIP_WINDOW_SIZE = DpSize(440.dp, 660.dp)

fun main() {
    val container = DesktopAppContainer()

    application {
        var isPipMode by remember { mutableStateOf(false) }
        val windowState = rememberWindowState(
            width = DEFAULT_WINDOW_SIZE.width,
            height = DEFAULT_WINDOW_SIZE.height,
        )
        var normalWindowSize by remember { mutableStateOf(DEFAULT_WINDOW_SIZE) }

        fun enterPipMode() {
            if (!isPipMode) {
                normalWindowSize = windowState.size
                windowState.size = PIP_WINDOW_SIZE
                isPipMode = true
            }
        }

        fun exitPipMode() {
            if (isPipMode) {
                windowState.size = normalWindowSize
                isPipMode = false
            }
        }

        fun togglePipMode() {
            if (isPipMode) {
                exitPipMode()
            } else {
                enterPipMode()
            }
        }

        Window(
            onCloseRequest = {
                container.close()
                exitApplication()
            },
            title = "Mihon",
            state = windowState,
            alwaysOnTop = isPipMode,
        ) {
            MihonDesktopApp(
                container = container,
                isPipMode = isPipMode,
                onTogglePipMode = ::togglePipMode,
                onExitPipMode = ::exitPipMode,
            )
        }
    }
}
