package mihon.feature.upcoming

import kotlinx.datetime.LocalDate
import tachiyomi.domain.manga.model.Manga

sealed interface UpcomingUIModel {
    val key: String

    data class Header(val date: LocalDate, val mangaCount: Int) : UpcomingUIModel {
        override val key: String get() = "upcoming-header-$date"
    }

    data class Item(val manga: Manga) : UpcomingUIModel {
        override val key: String get() = "upcoming-${manga.id}"
    }
}
