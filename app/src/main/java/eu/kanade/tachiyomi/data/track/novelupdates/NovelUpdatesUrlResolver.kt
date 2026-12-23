package eu.kanade.tachiyomi.data.track.novelupdates

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.R
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.manga.service.TrackerUrlResolver

@Inject
@ContributesIntoSet(AppScope::class)
class NovelUpdatesUrlResolver : TrackerUrlResolver {
    override val mangaTracker = MangaTracker.NovelUpdates

    override val name = "Novel Updates"

    override fun getLogo() = R.drawable.brand_novelupdates

    override fun url(remoteId: String) = "https://www.novelupdates.com/series/$remoteId/"
}
