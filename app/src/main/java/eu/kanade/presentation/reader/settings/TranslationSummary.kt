package eu.kanade.presentation.reader.settings

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import dev.icerock.moko.resources.StringResource
import mihon.core.translation.TranslationModel
import mihon.core.translation.TranslationModels
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

/**
 * What to show below the setting to translate with [model]: what it does, or how its download is going.
 */
@Composable
internal fun translationSummary(isEnabled: Boolean, models: TranslationModels, model: TranslationModel): String {
    val state by models.state(model).collectAsState()
    val current = state
    return when {
        isEnabled && current is TranslationModels.State.Downloading -> stringResource(
            MR.strings.pref_translate_pages_downloading,
            (current.progress * 100).toInt(),
        )
        isEnabled && current == TranslationModels.State.Stopped ->
            stringResource(MR.strings.pref_translate_pages_failed)
        current == TranslationModels.State.Ready -> stringResource(MR.strings.pref_translate_pages_summary_downloaded)
        else -> stringResource(MR.strings.pref_translate_pages_summary, model.formattedDownloadSize())
    }
}

@Composable
internal fun TranslationModel.formattedDownloadSize(): String {
    return Formatter.formatShortFileSize(LocalContext.current, downloadSize)
}

internal val TranslationModel.titleRes: StringResource
    get() = when (this) {
        TranslationModel.Quality -> MR.strings.translation_model_quality
        TranslationModel.Fast -> MR.strings.translation_model_fast
    }

internal val TranslationModel.summaryRes: StringResource
    get() = when (this) {
        TranslationModel.Quality -> MR.strings.translation_model_quality_summary
        TranslationModel.Fast -> MR.strings.translation_model_fast_summary
    }
