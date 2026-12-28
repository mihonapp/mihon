package tachiyomi.domain.manga.interactor

import dev.zacsweers.metro.Inject
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import kotlin.time.Clock

@Inject
class FetchInterval(
    private val getChaptersByMangaId: GetChaptersByMangaId,
) {

    /**
     * Works out the entry's fetch interval and the next day to check it for new chapters.
     *
     * @param foundRelease whether the check that led here found new chapters.
     */
    suspend fun withFetchInterval(
        manga: Manga,
        dateTime: LocalDateTime,
        timeZone: TimeZone,
        window: ClosedRange<LocalDate>?,
        foundRelease: Boolean = false,
    ): MangaUpdate {
        val today = dateTime.date
        val currentWindow = window ?: getWindow(Clock.System.now().toLocalDateTime(timeZone).date)
        val schedule = if (manga.fetchInterval < 0) {
            // The check that found a release is the entry's last update
            val lastUpdate = if (foundRelease) today else manga.lastUpdate?.toLocalDateTime(timeZone)?.date
            ReleaseSchedule.fixed(-manga.fetchInterval, lastUpdate ?: today)
        } else {
            val chapters = getChaptersByMangaId.await(manga.id, applyScanlatorFilter = true)
            ReleaseSchedule.estimate(chapters, timeZone, today)
        }

        val expected = manga.nextUpdate
        // A release on or after the expected day means the next one is counted from it instead
        val isAwaitingRelease = expected != null &&
            expected in currentWindow &&
            (schedule.lastRelease == null || schedule.lastRelease < expected)
        val nextUpdate = when {
            foundRelease -> schedule.nextCheckAfterRelease(today)
            isAwaitingRelease -> expected
            else -> schedule.nextCheck(today)
        }

        return MangaUpdate(manga.id) {
            this.nextUpdate = nextUpdate
            fetchInterval = if (manga.fetchInterval < 0) manga.fetchInterval else schedule.interval
        }
    }

    fun getWindow(today: LocalDate): ClosedRange<LocalDate> {
        return today.minus(GRACE_PERIOD)..today.plus(GRACE_PERIOD)
    }

    companion object {
        const val MAX_INTERVAL = 28

        private val GRACE_PERIOD = DatePeriod(days = 1)
    }
}
