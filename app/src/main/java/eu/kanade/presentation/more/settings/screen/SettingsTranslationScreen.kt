package eu.kanade.presentation.more.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.presentation.reader.settings.formattedDownloadSize
import eu.kanade.presentation.reader.settings.summaryRes
import eu.kanade.presentation.reader.settings.titleRes
import eu.kanade.presentation.reader.settings.translationSummary
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import mihon.app.di.appGraph
import mihon.core.translation.TranslationModel
import mihon.core.translation.TranslationModels
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

@Serializable
data object SettingsTranslationScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.pref_category_translation

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val readerPreferences = remember { context.appGraph.readerPreferences }
        val translationModels = remember { context.appGraph.translationModels }
        if (!translationModels.isSupported) {
            return listOf(
                Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.pref_translate_pages_unsupported)),
            )
        }

        LaunchedEffect(Unit) {
            translationModels.supportedModels.forEach { val _ = translationModels.checkDownloaded(it) }
        }
        val translatePages by readerPreferences.translatePages.collectAsState()
        val model by readerPreferences.translationModel.collectAsState()
        return listOf(
            Preference.PreferenceItem.SwitchPreference(
                preference = readerPreferences.translatePages,
                title = stringResource(MR.strings.pref_translate_pages),
                subtitle = translationSummary(translatePages, translationModels, model),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = readerPreferences.translationModel,
                entries = translationModels.supportedModels.associateWith {
                    "${stringResource(it.titleRes)}\n${stringResource(it.summaryRes, it.formattedDownloadSize())}"
                },
                title = stringResource(MR.strings.pref_translation_model),
                subtitle = "${stringResource(model.titleRes)} (${model.modelName})",
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = readerPreferences.skipEnglishTranslation,
                title = stringResource(MR.strings.pref_skip_english_translation),
                subtitle = stringResource(MR.strings.pref_skip_english_translation_summary),
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = readerPreferences.showTranslationStatus,
                title = stringResource(MR.strings.pref_show_translation_status),
                subtitle = stringResource(MR.strings.pref_show_translation_status_summary),
            ),
            Preference.PreferenceItem.SwitchPreference(
                preference = readerPreferences.showTranslationText,
                title = stringResource(MR.strings.pref_show_translation_text),
                subtitle = stringResource(MR.strings.pref_show_translation_text_summary),
            ),
        ) + translationModels.supportedModels.mapNotNull {
            val isInUse = translatePages && it == model
            if (isInUse) null else deletePreference(translationModels, it)
        } + Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.pref_translation_info))
    }

    @Composable
    private fun deletePreference(models: TranslationModels, model: TranslationModel): Preference? {
        val state by models.state(model).collectAsState()
        if (state != TranslationModels.State.Ready) return null
        val scope = rememberCoroutineScope()
        return Preference.PreferenceItem.TextPreference(
            title = stringResource(MR.strings.pref_delete_translation_model, model.modelName),
            subtitle = stringResource(MR.strings.pref_delete_translation_model_summary),
            onClick = { scope.launch { models.delete(model) } },
        )
    }
}
