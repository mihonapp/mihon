package eu.kanade.presentation.reader.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.domain.manga.model.chapterJoinMode
import eu.kanade.domain.manga.model.continuousChapterGapDp
import eu.kanade.domain.manga.model.continuousDownloadAheadCount
import eu.kanade.domain.manga.model.continuousDownloadAheadEnabled
import eu.kanade.domain.manga.model.continuousJoinBufferBack
import eu.kanade.domain.manga.model.continuousJoinBufferForward
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReaderSettingsViewModel
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.CheckboxItem
import tachiyomi.presentation.core.components.HeadingItem
import tachiyomi.presentation.core.components.SettingsChipRow
import tachiyomi.presentation.core.components.SliderItem
import tachiyomi.presentation.core.i18n.stringResource

@Composable
internal fun ChapterJoinSettings(viewModel: ReaderSettingsViewModel) {
    HeadingItem(MR.strings.pref_category_chapters)

    val manga by viewModel.mangaFlow.collectAsState()
    val chapterJoinMode = remember(manga) { manga?.chapterJoinMode() ?: ReaderPreferences.ChapterJoinMode.DEFAULT }
    SettingsChipRow(MR.strings.pref_chapter_join_mode) {
        ReaderPreferences.ChapterJoinMode.entries.forEach { mode ->
            FilterChip(
                selected = mode == chapterJoinMode,
                onClick = { viewModel.setChapterJoinMode(mode) },
                label = { Text(stringResource(mode.titleRes)) },
            )
        }
    }

    if (chapterJoinMode == ReaderPreferences.ChapterJoinMode.CONTINUOUS) {
        val gap = remember(manga) {
            manga?.continuousChapterGapDp(viewModel.preferences) ?: viewModel.preferences.continuousChapterGap.get()
        }
        val valueLabel = if (gap == 0) {
            stringResource(MR.strings.pref_continuous_chapter_gap_none)
        } else {
            stringResource(MR.strings.pref_continuous_chapter_gap_value, gap)
        }
        SliderItem(
            value = gap,
            valueRange = ReaderPreferences.CHAPTER_JOIN_GAP_MIN..ReaderPreferences.CHAPTER_JOIN_GAP_MAX,
            label = stringResource(MR.strings.pref_continuous_chapter_gap),
            valueString = valueLabel,
            onChange = { viewModel.setContinuousChapterGapDp(it) },
            pillColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )

        val bufferBack = remember(manga) {
            manga?.continuousJoinBufferBack() ?: ReaderPreferences.CONTINUOUS_JOIN_BUFFER_BACK_DEFAULT
        }
        SliderItem(
            value = bufferBack,
            valueRange = ReaderPreferences.CONTINUOUS_JOIN_BUFFER_MIN..ReaderPreferences.CONTINUOUS_JOIN_BUFFER_MAX,
            label = stringResource(MR.strings.pref_continuous_join_buffer_back),
            valueString = stringResource(MR.strings.pref_continuous_join_buffer_value, bufferBack),
            onChange = { viewModel.setContinuousJoinBufferBack(it) },
            pillColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )

        val bufferForward = remember(manga) {
            manga?.continuousJoinBufferForward() ?: ReaderPreferences.CONTINUOUS_JOIN_BUFFER_FORWARD_DEFAULT
        }
        SliderItem(
            value = bufferForward,
            valueRange = ReaderPreferences.CONTINUOUS_JOIN_BUFFER_MIN..ReaderPreferences.CONTINUOUS_JOIN_BUFFER_MAX,
            label = stringResource(MR.strings.pref_continuous_join_buffer_forward),
            valueString = stringResource(MR.strings.pref_continuous_join_buffer_value, bufferForward),
            onChange = { viewModel.setContinuousJoinBufferForward(it) },
            pillColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )

        ContinuousDownloadAheadSettings(viewModel)
    }
}

@Composable
private fun ContinuousDownloadAheadSettings(viewModel: ReaderSettingsViewModel) {
    val manga by viewModel.mangaFlow.collectAsState()
    val downloadAheadEnabled = remember(manga) { manga?.continuousDownloadAheadEnabled() ?: false }
    Text(
        text = stringResource(MR.strings.pref_continuous_download_ahead_recommendation),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    CheckboxItem(
        label = stringResource(MR.strings.pref_continuous_download_ahead),
        checked = downloadAheadEnabled,
        onClick = { viewModel.setContinuousDownloadAheadEnabled(!downloadAheadEnabled) },
    )
    if (downloadAheadEnabled) {
        val count = remember(manga) {
            manga?.continuousDownloadAheadCount() ?: ReaderPreferences.CONTINUOUS_DOWNLOAD_AHEAD_DEFAULT
        }
        SliderItem(
            value = count,
            valueRange =
            ReaderPreferences.CONTINUOUS_DOWNLOAD_AHEAD_MIN..ReaderPreferences.CONTINUOUS_DOWNLOAD_AHEAD_MAX,
            label = stringResource(MR.strings.pref_continuous_download_ahead_count),
            valueString = stringResource(MR.strings.pref_continuous_join_buffer_value, count),
            onChange = { viewModel.setContinuousDownloadAheadCount(it) },
            pillColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        )
    }
}
