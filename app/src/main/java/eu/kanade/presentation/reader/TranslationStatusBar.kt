package eu.kanade.presentation.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.theme.TachiyomiPreviewTheme
import mihon.core.translation.TranslationModels
import mihon.core.translation.TranslationProgress
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.DurationUnit

/**
 * How far the translation of the current page is, or the download of what it takes. A null [progress] is a page that
 * hasn't loaded yet. Without [showText], there's nothing left once it's done.
 */
@Composable
fun TranslationStatusBar(
    modelsState: TranslationModels.State,
    progress: TranslationProgress?,
    showText: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (showText) {
            Text(
                text = if (modelsState == TranslationModels.State.Ready) {
                    progressText(progress ?: TranslationProgress.Waiting)
                } else {
                    downloadText(modelsState)
                },
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        val fraction = when {
            modelsState is TranslationModels.State.Downloading -> modelsState.progress
            progress is TranslationProgress.ReadingText -> progress.readCount.toFloat() / progress.totalCount
            progress is TranslationProgress.Translating -> progress.translatedCount.toFloat() / progress.totalCount
            else -> null
        }
        val isDone = modelsState == TranslationModels.State.Ready && progress?.isDone == true
        if (fraction != null) {
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        } else if (!isDone) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun downloadText(state: TranslationModels.State): String {
    return if (state is TranslationModels.State.Downloading) {
        stringResource(MR.strings.pref_translate_pages_downloading, (state.progress * 100).toInt())
    } else {
        stringResource(MR.strings.translation_status_download)
    }
}

@Composable
private fun progressText(progress: TranslationProgress): String {
    return when (progress) {
        TranslationProgress.Waiting -> stringResource(MR.strings.translation_status_waiting)
        TranslationProgress.LoadingModels -> stringResource(MR.strings.translation_status_loading)
        TranslationProgress.FindingText -> stringResource(MR.strings.translation_status_finding)
        is TranslationProgress.ReadingText ->
            stringResource(MR.strings.translation_status_reading, progress.readCount, progress.totalCount)
        is TranslationProgress.Translating ->
            stringResource(MR.strings.translation_status_translating, progress.translatedCount, progress.totalCount)
        is TranslationProgress.Finished -> stringResource(
            MR.strings.translation_status_finished,
            Locale.forLanguageTag(progress.language.code).displayLanguage,
            progress.textCount,
            progress.findingDuration.inSeconds(),
            progress.readingDuration.inSeconds(),
            progress.firstTranslationDuration.inSeconds(),
            progress.translationDuration.inSeconds(),
        )
        TranslationProgress.NoText -> stringResource(MR.strings.translation_status_no_text)
        is TranslationProgress.Failed -> stringResource(MR.strings.translation_status_failed, progress.reason)
    }
}

private fun Duration.inSeconds() = toString(DurationUnit.SECONDS, decimals = 1).removeSuffix("s")

@PreviewLightDark
@Composable
private fun TranslationStatusBarPreview() {
    TachiyomiPreviewTheme {
        TranslationStatusBar(
            modelsState = TranslationModels.State.Ready,
            progress = TranslationProgress.Translating(translatedCount = 3, totalCount = 8),
            showText = true,
        )
    }
}
