package eu.kanade.presentation.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.util.rememberNow
import eu.kanade.presentation.util.toDurationString
import eu.kanade.tachiyomi.source.model.Page
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Lock
import mihon.icons.materialsymbols.rounded.Schedule
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

@Composable
fun ReaderLockedChapter(
    chapter: Chapter,
    status: Page.State,
    onLoad: () -> Unit,
    onOpenInWebView: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onButtonPressChange: ((pressed: Boolean) -> Unit)?,
) {
    val now by rememberNow(enabled = chapter.contentAccess is ContentAccess.Scheduled)
    val isLocked = chapter.contentAccess.isLockedAt(now)
    if (!isLocked && status !is Page.State.Error) {
        SideEffect(chapter.id) { onLoad() }
    }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Column(
            modifier = modifier.padding(horizontal = 32.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            val unlockAt = chapter.contentAccess.unlockAt
            if (isLocked) {
                val icon = if (unlockAt != null) MaterialSymbols.Rounded.Schedule else MaterialSymbols.Rounded.Lock
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
            }
            Text(
                text = chapter.name,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            if (isLocked) {
                Text(
                    text = if (unlockAt != null) {
                        stringResource(MR.strings.chapter_free_in, timeLeftText(unlockAt - now))
                    } else {
                        pluralStringResource(MR.plurals.chapters_locked, count = 1)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
            chapter.note?.let { note ->
                Text(
                    text = note,
                    modifier = Modifier.secondaryItemAlpha(),
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 6,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (status is Page.State.Error) {
                Text(
                    text = stringResource(MR.strings.transition_pages_error, status.error.message ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
            if (status == Page.State.LoadPage) {
                CircularProgressIndicator()
                Text(
                    text = stringResource(MR.strings.transition_pages_loading),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Buttons(
                    isFailed = status is Page.State.Error,
                    onLoad = onLoad,
                    onOpenInWebView = onOpenInWebView,
                    onButtonPressChange = onButtonPressChange,
                )
            }
        }
    }
}

@Composable
private fun Buttons(
    isFailed: Boolean,
    onLoad: () -> Unit,
    onOpenInWebView: (() -> Unit)?,
    onButtonPressChange: ((pressed: Boolean) -> Unit)?,
) {
    val loadText = stringResource(if (isFailed) MR.strings.action_retry else MR.strings.action_load_anyway)
    val buttonModifier = onButtonPressChange?.let { Modifier.reportPress(it) } ?: Modifier
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (onOpenInWebView != null) {
            Button(onClick = onOpenInWebView, modifier = buttonModifier) {
                Text(stringResource(MR.strings.action_open_in_web_view))
            }
        }
        OutlinedButton(onClick = onLoad, modifier = buttonModifier) {
            Text(loadText)
        }
    }
}

@Composable
private fun timeLeftText(timeLeft: Duration): String {
    val days = timeLeft.inWholeDays.toInt()
    if (days > 0) return pluralStringResource(MR.plurals.day, count = days, days)
    val wholeMinutes = timeLeft.inWholeMinutes.coerceAtLeast(1).minutes
    return wholeMinutes.toDurationString(LocalContext.current, fallback = "")
}
