package eu.kanade.presentation.manga.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.ui.manga.TranslationState
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun TranslationDot(
    state: TranslationState,
    modifier: Modifier = Modifier,
) {
    val label = when (state) {
        TranslationState.Missing -> MR.strings.tap_to_translate_state_missing
        TranslationState.Loading -> MR.strings.tap_to_translate_state_loading
        TranslationState.Ready -> MR.strings.tap_to_translate_state_ready
    }
    val color = when (state) {
        TranslationState.Missing -> Color(0xFFE53935)
        TranslationState.Loading -> Color(0xFF2196F3)
        TranslationState.Ready -> Color(0xFF43A047)
    }
    val description = stringResource(label)
    Spacer(
        modifier = modifier
            .size(8.dp)
            .background(color, CircleShape)
            .semantics { contentDescription = description },
    )
}
