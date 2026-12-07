package mihon.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import mihon.desktop.ui.MihonDesktopApp

fun main() {
    val container = DesktopAppContainer()

    application {
        Window(
            onCloseRequest = {
                container.close()
                exitApplication()
            },
            title = "Mihon",
            state = rememberWindowState(width = 1280.dp, height = 820.dp),
        ) {
            MihonDesktopApp(container)
        }
    }
}
