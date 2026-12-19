package eu.kanade.presentation.reader.components

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.theme.TachiyomiPreviewTheme
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.Remove
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import mihon.presentation.core.util.isTabletUi
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * Buttons to speed up, start and slow down scrolling or turning pages on their own, above the chapter navigator.
 */
@Composable
fun AutoScrollControls(
    onFaster: () -> Unit,
    onStart: () -> Unit,
    onSlower: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Match with the chapter navigator
    val horizontalPadding = if (isTabletUi()) 24.dp else 8.dp
    val backgroundColor = MaterialTheme.colorScheme
        .surfaceColorAtElevation(3.dp)
        .copy(alpha = if (isSystemInDarkTheme()) 0.9f else 0.95f)
    val buttonColor = IconButtonDefaults.filledIconButtonColors(containerColor = backgroundColor)

    Column(modifier = modifier.padding(horizontal = horizontalPadding)) {
        FilledIconButton(onClick = onFaster, colors = buttonColor) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Add,
                contentDescription = stringResource(MR.strings.action_auto_scroll_faster),
            )
        }
        FilledIconButton(onClick = onStart, colors = buttonColor) {
            Icon(
                imageVector = MaterialSymbols.RoundedFilled.PlayArrow,
                contentDescription = stringResource(MR.strings.action_start_auto_scroll),
            )
        }
        FilledIconButton(onClick = onSlower, colors = buttonColor) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Remove,
                contentDescription = stringResource(MR.strings.action_auto_scroll_slower),
            )
        }
    }
}

@Preview
@Composable
private fun AutoScrollControlsPreview() {
    TachiyomiPreviewTheme {
        AutoScrollControls(onFaster = {}, onStart = {}, onSlower = {})
    }
}
