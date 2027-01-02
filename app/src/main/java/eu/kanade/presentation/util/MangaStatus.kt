package eu.kanade.presentation.util

import androidx.compose.ui.graphics.vector.ImageVector
import dev.icerock.moko.resources.StringResource
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.AttachMoney
import mihon.icons.materialsymbols.rounded.Block
import mihon.icons.materialsymbols.rounded.Check
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.DoneAll
import mihon.icons.materialsymbols.rounded.HourglassEmpty
import mihon.icons.materialsymbols.rounded.Schedule
import mihon.icons.materialsymbols.rounded.UpdateDisabled
import mihon.icons.materialsymbols.roundedfilled.Pause
import tachiyomi.domain.manga.model.MangaStatus
import tachiyomi.i18n.MR

val MangaStatus.labelRes: StringResource
    get() = when (this) {
        MangaStatus.Unknown -> MR.strings.unknown
        MangaStatus.Ongoing -> MR.strings.ongoing
        MangaStatus.Completed -> MR.strings.completed
        MangaStatus.Licensed -> MR.strings.licensed
        MangaStatus.PublishingFinished -> MR.strings.publishing_finished
        MangaStatus.Cancelled -> MR.strings.cancelled
        MangaStatus.OnHiatus -> MR.strings.on_hiatus
        MangaStatus.Dropped -> MR.strings.dropped
        MangaStatus.Upcoming -> MR.strings.upcoming
    }

val MangaStatus.icon: ImageVector
    get() = when (this) {
        MangaStatus.Unknown -> MaterialSymbols.Rounded.Block
        MangaStatus.Ongoing -> MaterialSymbols.Rounded.Schedule
        MangaStatus.Completed -> MaterialSymbols.Rounded.DoneAll
        MangaStatus.Licensed -> MaterialSymbols.Rounded.AttachMoney
        MangaStatus.PublishingFinished -> MaterialSymbols.Rounded.Check
        MangaStatus.Cancelled -> MaterialSymbols.Rounded.Close
        MangaStatus.OnHiatus -> MaterialSymbols.RoundedFilled.Pause
        MangaStatus.Dropped -> MaterialSymbols.Rounded.UpdateDisabled
        MangaStatus.Upcoming -> MaterialSymbols.Rounded.HourglassEmpty
    }
