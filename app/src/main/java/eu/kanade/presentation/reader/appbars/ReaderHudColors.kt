package eu.kanade.presentation.reader.appbars

import androidx.compose.ui.graphics.Color

/** The desktop reader's controls stay dark over the page whatever the app theme, so the page keeps the focus. */
object ReaderHudColors {
    val Background = Color(0xD916161C)
    val Text = Color(0xFFF3F3F7)
    val Subtext = Color(0xFFB4B4C2)
    val Disabled = Subtext.copy(alpha = 0.4f)
}
