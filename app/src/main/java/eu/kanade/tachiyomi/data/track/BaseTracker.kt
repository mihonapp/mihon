package eu.kanade.tachiyomi.data.track

import android.content.Context
import androidx.annotation.CallSuper
import eu.kanade.domain.track.interactor.AddTracks
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.util.lang.toLocalDate
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import logcat.LogPriority
import okhttp3.OkHttpClient
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.track.interactor.UpsertTrack
import tachiyomi.domain.track.model.TrackDate
import kotlin.time.Clock
import kotlin.time.Instant
import tachiyomi.domain.track.model.Track as DomainTrack

abstract class BaseTracker(
    override val id: Long,
    override val name: String,
    dependencies: TrackerDependencies,
) : Tracker {

    val trackPreferences: TrackPreferences = dependencies.trackPreferences
    val networkService: NetworkHelper by dependencies.networkHelper

    private val context: Context = dependencies.context
    private val addTracks: AddTracks by dependencies.addTracks
    private val upsertTrack: UpsertTrack by dependencies.upsertTrack

    override val client: OkHttpClient
        get() = networkService.client

    // Application and remote support for reading dates
    override val supportsReadingDates: Boolean = false

    override val keepsTimeOfReadingDates: Boolean = false

    override val supportsVolumes: Boolean = false

    override val supportsFractionalVolumes: Boolean = false

    override val supportsFractionalChapters: Boolean = false

    override val supportsPrivateTracking: Boolean = false

    override fun toTrackDate(instant: Instant): TrackDate {
        return if (keepsTimeOfReadingDates) {
            // Trackers don't keep more than milliseconds
            TrackDate.Moment(Instant.fromEpochMilliseconds(instant.toEpochMilliseconds()))
        } else {
            TrackDate.Day(instant.toLocalDate())
        }
    }

    // TODO: Store all scores as 10 point in the future maybe?
    override fun get10PointScore(track: DomainTrack): Double {
        return track.score
    }

    override fun indexToScore(index: Int): Double {
        return index.toDouble()
    }

    @CallSuper
    override fun logout() {
        trackPreferences.setCredentials(this, "", "")
    }

    override val isLoggedIn: Boolean
        get() = getUsername().isNotEmpty() &&
            getPassword().isNotEmpty()

    override val isLoggedInFlow: Flow<Boolean> by lazy {
        combine(
            trackPreferences.trackUsername(this).changes(),
            trackPreferences.trackPassword(this).changes(),
        ) { username, password ->
            username.isNotEmpty() && password.isNotEmpty()
        }
    }

    final override val isRefreshingFlow: StateFlow<Boolean>
        field: MutableStateFlow<Boolean> = MutableStateFlow(false)

    final override val refreshResultFlow: SharedFlow<RefreshResult>
        field: MutableSharedFlow<RefreshResult> = MutableSharedFlow(extraBufferCapacity = 1)

    final override suspend fun refreshUser() {
        // Trackers must implement RefreshableProfileTracker for this to have any effect
        if (this !is RefreshableProfileTracker) return

        // This wraps the call to RefreshableProfileTracker.updateUserConfig() to ensure proper refresh flow setting
        isRefreshingFlow.value = true
        try {
            updateUserConfig()
            refreshResultFlow.emit(RefreshResult.Success)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e) { "Failed to update user config id=$id" }
            refreshResultFlow.emit(RefreshResult.Error(e.message ?: "Failed with unknown error"))
        } finally {
            isRefreshingFlow.value = false
        }
    }

    override fun getUsername() = trackPreferences.trackUsername(this).get()

    override fun getDisplayUsername(): String = trackPreferences.trackDisplayUsername(this).get()

    override fun saveDisplayUsername(displayName: String) = trackPreferences.trackDisplayUsername(this).set(displayName)

    override fun getPassword() = trackPreferences.trackPassword(this).get()

    override fun saveCredentials(username: String, password: String) {
        trackPreferences.setCredentials(this, username, password)
    }

    override suspend fun register(item: Track, mangaId: Long) {
        item.manga_id = mangaId
        try {
            addTracks.bind(this, item, mangaId)
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) {
                context.toast(e.message)
            }
        }
    }

    override suspend fun setRemoteStatus(track: Track, status: Long) {
        track.status = status
        if (track.status == getCompletionStatus()) {
            track.fillCompletedProgress()
            if (track.finished_reading_date == null) {
                track.finished_reading_date = toTrackDate(Clock.System.now())
            }
        }
        updateRemote(track)
    }

    override suspend fun setRemoteProgress(
        track: Track,
        volumeNumber: Int?,
        chapterNumber: Int?,
    ) {
        val hasProgress = track.last_volume_read > 0.0 || track.last_chapter_read > 0.0
        val isAdvancing = (volumeNumber != null && volumeNumber > track.last_volume_read) ||
            (chapterNumber != null && chapterNumber > track.last_chapter_read)
        if (!hasProgress && isAdvancing && track.status != getRereadingStatus()) {
            track.status = getReadingStatus()
            if (supportsReadingDates && track.started_reading_date == null) {
                track.started_reading_date = toTrackDate(Clock.System.now())
            }
        }
        if (volumeNumber != null) track.last_volume_read = volumeNumber.toDouble()
        if (chapterNumber != null) track.last_chapter_read = chapterNumber.toDouble()
        val completedChapter = chapterNumber != null &&
            track.total_chapters > 0 &&
            track.last_chapter_read.toLong() == track.total_chapters
        val completedVolume = volumeNumber != null &&
            track.total_volumes > 0 &&
            track.last_chapter_read == 0.0 &&
            track.last_volume_read.toLong() == track.total_volumes
        if (completedChapter || completedVolume) {
            track.status = getCompletionStatus()
            track.fillCompletedProgress()
            track.finished_reading_date = toTrackDate(Clock.System.now())
        }
        updateRemote(track)
    }

    override suspend fun setRemoteScore(track: Track, scoreString: String) {
        track.score = indexToScore(getScoreList().indexOf(scoreString))
        updateRemote(track)
    }

    override suspend fun setRemoteStartDate(track: Track, date: TrackDate?) {
        track.started_reading_date = date
        updateRemote(track)
    }

    override suspend fun setRemoteFinishDate(track: Track, date: TrackDate?) {
        track.finished_reading_date = date
        updateRemote(track)
    }

    override suspend fun setRemotePrivate(track: Track, private: Boolean) {
        track.private = private
        updateRemote(track)
    }

    private fun Track.fillCompletedProgress() {
        if (total_volumes > 0) {
            last_volume_read = maxOf(last_volume_read, total_volumes.toDouble())
        }
        if (total_chapters > 0) {
            last_chapter_read = maxOf(last_chapter_read, total_chapters.toDouble())
        }
    }

    private suspend fun updateRemote(track: Track): Unit = withContext(Dispatchers.IO) {
        try {
            val _ = update(track)
            track.toDomainTrack(idRequired = false)?.let {
                upsertTrack.await(it)
            }
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to update remote track data id=$id" }
            withContext(Dispatchers.Main) {
                context.toast(e.message)
            }
        }
    }
}

sealed interface RefreshResult {
    data object Success : RefreshResult
    data class Error(val msg: String) : RefreshResult
}
