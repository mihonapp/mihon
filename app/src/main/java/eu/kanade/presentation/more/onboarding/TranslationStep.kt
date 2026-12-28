package eu.kanade.presentation.more.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.reader.settings.formattedDownloadSize
import eu.kanade.presentation.reader.settings.summaryRes
import eu.kanade.presentation.reader.settings.titleRes
import eu.kanade.presentation.reader.settings.translationSummary
import mihon.app.di.appGraph
import mihon.core.translation.TranslationModel
import mihon.core.translation.TranslationModels
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.CheckboxItem
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

internal class TranslationStep : OnboardingStep {

    override val isComplete: Boolean = true

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val preferences = remember { context.appGraph.readerPreferences }
        val translatePages by preferences.translatePages.collectAsState()
        val model by preferences.translationModel.collectAsState()
        val translationModels = remember { context.appGraph.translationModels }

        Column(
            modifier = Modifier.padding(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            val textModifier = Modifier.padding(horizontal = 16.dp)
            Text(stringResource(MR.strings.onboarding_translation_question), textModifier)
            Text(
                text = stringResource(MR.strings.onboarding_translation_description),
                style = MaterialTheme.typography.bodySmall,
                modifier = textModifier,
            )
            CheckboxItem(
                label = stringResource(MR.strings.pref_translate_pages),
                pref = preferences.translatePages,
            )
            if (!translatePages) return@Column
            translationModels.supportedModels.forEach {
                ModelItem(
                    model = it,
                    isSelected = it == model,
                    onClick = { preferences.translationModel.set(it) },
                )
            }
            CheckboxItem(
                label = stringResource(MR.strings.pref_skip_english_translation),
                pref = preferences.skipEnglishTranslation,
            )
            CheckboxItem(
                label = stringResource(MR.strings.pref_show_translation_status),
                pref = preferences.showTranslationStatus,
            )
            DownloadProgress(translationModels, model, textModifier)
        }
    }

    @Composable
    private fun ModelItem(model: TranslationModel, isSelected: Boolean, onClick: () -> Unit) {
        Row(
            modifier = Modifier
                .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = MaterialTheme.padding.small),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = isSelected, onClick = null)
            Column {
                Text("${stringResource(model.titleRes)} (${model.modelName})")
                Text(
                    text = stringResource(model.summaryRes, model.formattedDownloadSize()),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    @Composable
    private fun DownloadProgress(translationModels: TranslationModels, model: TranslationModel, modifier: Modifier) {
        val state by translationModels.state(model).collectAsState()
        val downloading = state as? TranslationModels.State.Downloading
        if (downloading != null) {
            LinearProgressIndicator(
                progress = { downloading.progress },
                modifier = modifier.fillMaxWidth(),
            )
        }
        Text(
            text = translationSummary(isEnabled = true, translationModels, model),
            style = MaterialTheme.typography.bodySmall,
            modifier = modifier,
        )
        if (downloading != null) {
            Text(
                text = stringResource(MR.strings.onboarding_translation_continue),
                style = MaterialTheme.typography.bodySmall,
                modifier = modifier,
            )
        }
    }
}
