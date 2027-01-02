package eu.kanade.presentation.manga.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun TapToTranslateDialog(
    isEnabled: Boolean,
    englishTitle: String?,
    onDismissRequest: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onChooseEnglishVersion: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.tap_to_translate)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium)) {
                Text(text = stringResource(MR.strings.tap_to_translate_description))
                if (englishTitle != null) {
                    Text(text = stringResource(MR.strings.tap_to_translate_english_version, englishTitle))
                }
            }
        },
        dismissButton = {
            if (isEnabled || englishTitle != null) {
                TextButton(
                    onClick = {
                        onDismissRequest()
                        onEnabledChange(!isEnabled)
                    },
                ) {
                    val label = if (isEnabled) MR.strings.action_disable else MR.strings.action_enable
                    Text(text = stringResource(label))
                }
            } else {
                TextButton(onClick = onDismissRequest) {
                    Text(text = stringResource(MR.strings.action_cancel))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismissRequest()
                    onChooseEnglishVersion()
                },
            ) {
                val label = if (englishTitle == null) {
                    MR.strings.tap_to_translate_choose_version
                } else {
                    MR.strings.tap_to_translate_change_version
                }
                Text(text = stringResource(label))
            }
        },
    )
}
