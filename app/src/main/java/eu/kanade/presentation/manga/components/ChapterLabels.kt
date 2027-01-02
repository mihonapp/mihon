package eu.kanade.presentation.manga.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.util.system.LocaleHelper
import mihon.core.common.MangaOrdinal
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Lock
import mihon.icons.materialsymbols.rounded.LockOpenRight
import mihon.icons.materialsymbols.rounded.Schedule
import mihon.icons.materialsymbols.rounded.Translate
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ContentAccess
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

@Composable
internal fun chapterTitle(chapter: Chapter, manga: Manga): String {
    val volume = chapter.volume?.toString()
    val number = chapter.number?.toString()
    return when {
        manga.displayMode != Manga.CHAPTER_DISPLAY_NUMBER -> chapter.name
        volume != null && number != null -> {
            stringResource(MR.strings.volume_chapter_short, volume, number)
        }
        volume != null -> stringResource(MR.strings.volume_short, volume)
        number != null -> stringResource(MR.strings.display_mode_chapter, number)
        else -> chapter.name
    }
}

@Composable
internal fun shortVolumeTitle(volume: MangaOrdinal?, number: MangaOrdinal?): String? = when {
    volume == null -> null
    number == null -> stringResource(MR.strings.volume_short, volume.toString())
    else -> stringResource(MR.strings.volume_chapter_short, volume.toString(), number.toString())
}

internal fun Chapter.languageIfOther(manga: Manga): String? {
    return language.takeIf { it != manga.language }
}

@Composable
internal fun ChapterAccessLabel(
    contentAccess: ContentAccess,
    now: Instant,
    isShort: Boolean,
    modifier: Modifier = Modifier,
) {
    val isLocked = contentAccess.isLockedAt(now)
    if (!isLocked && contentAccess != ContentAccess.Unlocked) return

    val timeLeft = contentAccess.unlockAt?.let { timeLeftText(it - now) }
    val text = when {
        !isLocked -> stringResource(MR.strings.chapter_unlocked)
        timeLeft != null -> stringResource(MR.strings.chapter_free_in, timeLeft)
        else -> stringResource(MR.strings.chapter_locked)
    }
    ChapterLabel(
        icon = when {
            !isLocked -> MaterialSymbols.Rounded.LockOpenRight
            timeLeft != null -> MaterialSymbols.Rounded.Schedule
            else -> MaterialSymbols.Rounded.Lock
        },
        text = if (isShort) timeLeft else text,
        color = if (isLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.clearAndSetSemantics { contentDescription = text },
    )
}

@Composable
internal fun ChapterLanguageLabel(
    language: String,
    modifier: Modifier = Modifier,
) {
    val name = LocaleHelper.getDisplayName(language)
    ChapterLabel(
        icon = MaterialSymbols.Rounded.Translate,
        text = LocaleHelper.getShortDisplayName(language, uppercase = true),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.clearAndSetSemantics { contentDescription = name },
    )
}

@Composable
private fun ChapterLabel(
    icon: ImageVector,
    text: String?,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.extraSmall)
            .heightIn(min = 16.dp)
            .padding(horizontal = MaterialTheme.padding.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(12.dp),
        )
        if (text != null) {
            Text(
                text = text,
                color = color,
                maxLines = 1,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@Composable
private fun timeLeftText(timeLeft: Duration): String = when {
    timeLeft >= 1.days -> stringResource(MR.strings.day_short, timeLeft.inWholeDays)
    timeLeft >= 1.hours -> stringResource(MR.strings.hour_short, timeLeft.inWholeHours)
    else -> stringResource(MR.strings.minute_short, timeLeft.inWholeMinutes.coerceAtLeast(1))
}
