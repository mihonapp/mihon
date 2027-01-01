package eu.kanade.tachiyomi.data.track.extension

import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.BaseTracker
import eu.kanade.tachiyomi.data.track.EnhancedTracker
import eu.kanade.tachiyomi.data.track.TrackerDependencies
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.ProgressSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.ReadingProgress
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.domain.track.model.Track as DomainTrack

/**
 * Syncs the entries of every extension whose sources are a [ProgressSource], each with its own source.
 */
@Inject
@SingleIn(AppScope::class)
class ExtensionTracker(
    dependencies: TrackerDependencies,
    private val extensionManager: Lazy<ExtensionManager>,
    private val sourceManager: Lazy<SourceManager>,
    private val getManga: Lazy<GetManga>,
) : BaseTracker(13L, dependencies.context.stringResource(MR.strings.extension_sync), dependencies),
    EnhancedTracker {

    companion object {
        const val UNREAD = 1L
        const val READING = 2L
        const val COMPLETED = 3L
    }

    // There is no account: it's in use while any extension is turned on
    override val isLoggedIn: Boolean
        get() = trackPreferences.syncedExtensions.get().isNotEmpty()

    override val isLoggedInFlow: Flow<Boolean> = trackPreferences.syncedExtensions.changes().map { it.isNotEmpty() }

    override val supportsFractionalChapters: Boolean = true

    override fun getLogo(): Int? = null

    override fun getStatusList(): List<Long> = listOf(UNREAD, READING, COMPLETED)

    override fun getStatus(status: Long): StringResource? = when (status) {
        UNREAD -> MR.strings.unread
        READING -> MR.strings.reading
        COMPLETED -> MR.strings.completed
        else -> null
    }

    override fun getReadingStatus(): Long = READING

    override fun getRereadingStatus(): Long = -1

    override fun getCompletionStatus(): Long = COMPLETED

    override fun getScoreList(): List<String> = emptyList()

    override fun displayScore(track: DomainTrack): String = ""

    override suspend fun update(track: Track, didReadChapter: Boolean): Track {
        // The source only keeps the progress, so another status wouldn't last
        track.status = statusOf(track.last_chapter_read, track.total_chapters)
        // 0 means nothing was read, while the source would take it as the chapter 0
        if (track.last_chapter_read <= 0) return track

        val manga = getManga(track)
        withContext(Dispatchers.IO) {
            getSource(manga).setReadingProgress(manga.toSManga(), track.last_chapter_read)
        }
        return track
    }

    override suspend fun bind(track: Track, hasReadChapters: Boolean): Track = track

    override suspend fun search(query: String): List<TrackSearch> = throw UnsupportedOperationException()

    override suspend fun refresh(track: Track): Track = track.apply { setProgress(getProgress(getManga(track))) }

    override suspend fun login(username: String, password: String) = throw UnsupportedOperationException()

    override fun loginNoop() = throw UnsupportedOperationException()

    override suspend fun accept(source: Source): Boolean {
        return source is ProgressSource &&
            extensionManager.value.getExtensionPackage(source.id) in trackPreferences.syncedExtensions.get()
    }

    override fun getAcceptedSources(): List<Long> = emptyList()

    override suspend fun match(manga: Manga): TrackSearch {
        val progress = getProgress(manga)
        return TrackSearch.create(id).apply {
            title = manga.title
            tracking_url = getSource(manga).getUrl(manga)
            setProgress(progress)
        }
    }

    override suspend fun isTrackFrom(track: DomainTrack, manga: Manga, source: Source?): Boolean {
        return track.trackerId == id
    }

    override suspend fun migrateTrack(
        track: DomainTrack,
        manga: Manga,
        oldSource: Source?,
        newSource: Source,
    ): DomainTrack? {
        val oldPackage = oldSource?.let { extensionManager.value.getExtensionPackage(it.id) }
        val isSameExtension = oldPackage == extensionManager.value.getExtensionPackage(newSource.id)
        return if (isSameExtension && accept(newSource)) {
            track.copy(title = manga.title, remoteUrl = newSource.getUrl(manga))
        } else {
            null
        }
    }

    override suspend fun updateUserConfig() = Unit

    private suspend fun getManga(track: Track): Manga = getManga.value.await(track.manga_id)!!

    private suspend fun getSource(manga: Manga): ProgressSource {
        val source = sourceManager.value.getOrStub(manga.source)
        return source as? ProgressSource ?: throw Exception("$source can't sync reading progress")
    }

    private suspend fun getProgress(manga: Manga): ReadingProgress = withContext(Dispatchers.IO) {
        getSource(manga).getReadingProgress(manga.toSManga())
    }

    private fun Track.setProgress(progress: ReadingProgress) {
        last_chapter_read = progress.lastChapterRead
        total_chapters = progress.totalChapters
        status = statusOf(progress.lastChapterRead, progress.totalChapters)
    }

    private fun statusOf(lastChapterRead: Double, totalChapters: Long): Long = when {
        lastChapterRead <= 0 -> UNREAD
        totalChapters > 0 && lastChapterRead >= totalChapters -> COMPLETED
        else -> READING
    }

    private fun Source.getUrl(manga: Manga): String {
        return (this as? HttpSource)?.let { runCatching { it.getMangaUrl(manga.toSManga()) }.getOrNull() }.orEmpty()
    }
}
