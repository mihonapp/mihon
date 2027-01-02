package eu.kanade.presentation.manga.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import eu.kanade.tachiyomi.util.system.LocaleHelper
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.LabeledCheckbox
import tachiyomi.presentation.core.components.material.TextButton
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun LanguageFilterDialog(
    availableLanguages: Set<String>,
    includedLanguages: Set<String>,
    onDismissRequest: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    val languages = remember(availableLanguages, includedLanguages) {
        (availableLanguages + includedLanguages)
            .map { it to LocaleHelper.getDisplayName(it).ifEmpty { it } }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second })
    }
    var selectedLanguages by rememberSaveable(includedLanguages, stateSaver = LanguageSetSaver) {
        mutableStateOf(includedLanguages)
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(MR.strings.show_languages)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(MR.strings.show_languages_summary),
                    modifier = Modifier.padding(bottom = MaterialTheme.padding.small),
                )
                languages.forEach { (language, name) ->
                    LabeledCheckbox(
                        label = name,
                        checked = language in selectedLanguages,
                        onCheckedChange = { isSelected ->
                            selectedLanguages = if (isSelected) {
                                selectedLanguages + language
                            } else {
                                selectedLanguages - language
                            }
                        },
                    )
                }
            }
        },
        confirmButton = {
            FlowRow {
                if (selectedLanguages.isNotEmpty()) {
                    TextButton(onClick = { selectedLanguages = emptySet() }) {
                        Text(text = stringResource(MR.strings.action_reset))
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onDismissRequest) {
                    Text(text = stringResource(MR.strings.action_cancel))
                }
                TextButton(
                    onClick = {
                        onConfirm(selectedLanguages)
                        onDismissRequest()
                    },
                ) {
                    Text(text = stringResource(MR.strings.action_ok))
                }
            }
        },
    )
}

private val LanguageSetSaver = listSaver<Set<String>, String>(
    save = { it.toList() },
    restore = { it.toSet() },
)
