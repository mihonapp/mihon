package eu.kanade.domain.manga.interactor

import android.content.Context
import dev.zacsweers.metro.Inject
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import mihon.sync.job.SyncJob
import tachiyomi.domain.manga.interactor.FetchInterval
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import kotlin.time.Clock

@Inject
class UpdateManga(
    private val context: Context,
    private val mangaRepository: MangaRepository,
    private val fetchInterval: FetchInterval,
    private val timeZoneContext: TimeZoneContext,
) {

    @IgnorableReturnValue
    suspend fun await(mangaUpdate: MangaUpdate): Boolean {
        return mangaRepository.update(mangaUpdate).also { updated ->
            if (updated) notifySyncIfFavoriteChanged(listOf(mangaUpdate))
        }
    }

    @IgnorableReturnValue
    suspend fun awaitAll(mangaUpdates: List<MangaUpdate>): Boolean {
        return mangaRepository.updateAll(mangaUpdates).also { updated ->
            if (updated) notifySyncIfFavoriteChanged(mangaUpdates)
        }
    }

    /**
     * Publishes library membership changes right away.
     *
     * Every path that adds or removes an entry — the entry screen, browsing, bulk removal from the
     * library, migration — funnels through here, so this is the one place that catches them all.
     * Updates that leave `favoriteAt` untouched, such as a metadata refresh during a library update,
     * are ignored; otherwise a library refresh would trigger a sync per entry.
     */
    private fun notifySyncIfFavoriteChanged(mangaUpdates: List<MangaUpdate>) {
        if (mangaUpdates.none { it.isSet(MangaUpdate::favoriteAt) }) return

        SyncJob.onUserAction(context)
    }

    @IgnorableReturnValue
    suspend fun awaitUpdateFetchInterval(
        manga: Manga,
        timeZone: TimeZone = timeZoneContext.currentTimeZone(),
        dateTime: LocalDateTime = Clock.System.now().toLocalDateTime(timeZone),
        window: ClosedRange<LocalDate>? = fetchInterval.getWindow(dateTime.date),
    ): Boolean {
        return mangaRepository.update(
            fetchInterval.withFetchInterval(manga, dateTime, timeZone, window),
        )
    }

    /**
     * Updates the fetch interval and marks the chapter list as changed in a single write.
     */
    @IgnorableReturnValue
    suspend fun awaitUpdateFetchIntervalAndLastUpdate(
        manga: Manga,
        timeZone: TimeZone,
        dateTime: LocalDateTime,
        window: ClosedRange<LocalDate>?,
        foundRelease: Boolean,
    ): Boolean {
        return mangaRepository.update(
            fetchInterval.withFetchInterval(manga, dateTime, timeZone, window, foundRelease).apply {
                lastUpdate = Clock.System.now()
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitUpdateCoverLastModified(mangaId: Long): Boolean {
        return mangaRepository.update(
            MangaUpdate(mangaId) {
                coverLastModified = Clock.System.now()
            },
        )
    }

    @IgnorableReturnValue
    suspend fun awaitUpdateFavorite(mangaId: Long, favorite: Boolean): Boolean {
        val update = when (favorite) {
            true -> MangaUpdate(mangaId) { favoriteAt = Clock.System.now() }
            false -> MangaUpdate(mangaId) { favoriteAt = null }
        }
        return await(update)
    }
}
