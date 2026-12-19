package eu.kanade.tachiyomi.data.track.animeplanet

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoSet
import dev.zacsweers.metro.Inject
import eu.kanade.tachiyomi.R
import tachiyomi.domain.manga.model.MangaTracker
import tachiyomi.domain.manga.service.TrackerUrlResolver

@Inject
@ContributesIntoSet(AppScope::class)
class AnimePlanetUrlResolver : TrackerUrlResolver {
    override val mangaTracker = MangaTracker.AnimePlanet

    override val name = "Anime-Planet"

    override fun getLogo() = R.drawable.brand_animeplanet

    override fun url(remoteId: String) = "https://www.anime-planet.com/manga/$remoteId"
}
