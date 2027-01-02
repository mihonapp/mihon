package eu.kanade.presentation.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

class StatusBarBackground {
    private val entries = mutableStateListOf<Entry>()

    val color: Color?
        get() = entries.lastOrNull()?.color

    @Composable
    fun Provide(color: Color?) {
        DisposableEffect(color) {
            val entry = color?.let(::Entry)
            if (entry != null) entries.add(entry)
            onDispose {
                if (entry != null) entries.remove(entry)
            }
        }
    }

    private class Entry(val color: Color)
}

val LocalStatusBarBackground = staticCompositionLocalOf { StatusBarBackground() }
