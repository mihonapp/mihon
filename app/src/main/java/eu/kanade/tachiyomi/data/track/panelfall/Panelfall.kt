package eu.kanade.tachiyomi.data.track.panelfall

import dev.icerock.moko.resources.StringResource
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.database.models.Track
import eu.kanade.tachiyomi.data.track.BaseTracker
import eu.kanade.tachiyomi.data.track.DeletableTracker
import eu.kanade.tachiyomi.data.track.TrackerDependencies
import eu.kanade.tachiyomi.data.track.model.TrackSearch
import kotlinx.serialization.json.Json
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.domain.track.model.Track as DomainTrack

/**
 * Panelfall (https://panelfall.com), a rating and reading tracker for manhwa,
 * manhua and webtoons. Signs in with OAuth 2 + PKCE; the token doesn't expire
 * and is revoked from the reader's Panelfall account. API docs:
 * https://panelfall.com/developers
 */
@Inject
@SingleIn(AppScope::class)
class Panelfall(
    dependencies: TrackerDependencies,
    private val json: Json,
) : BaseTracker(13L, "Panelfall", dependencies),
    DeletableTracker {

    companion object {
        const val READING = 1L
        const val COMPLETED = 2L
        const val ON_HOLD = 3L
        const val DROPPED = 4L
        const val PLAN_TO_READ = 5L

        private const val SEARCH_ID_PREFIX = "id:"
    }

    private val interceptor by lazy { PanelfallInterceptor(this) }
    private val api by lazy { PanelfallApi(id, client, interceptor, json) }

    override fun getLogo() = R.drawable.brand_panelfall

    override fun getStatusList(): List<Long> = listOf(READING, COMPLETED, ON_HOLD, DROPPED, PLAN_TO_READ)

    override fun getStatus(status: Long): StringResource? = when (status) {
        READING -> MR.strings.reading
        COMPLETED -> MR.strings.completed
        ON_HOLD -> MR.strings.on_hold
        DROPPED -> MR.strings.dropped
        PLAN_TO_READ -> MR.strings.plan_to_read
        else -> null
    }

    override fun getReadingStatus(): Long = READING

    override fun getRereadingStatus(): Long = -1L

    override fun getCompletionStatus(): Long = COMPLETED

    // Panelfall scores are whole numbers out of 10 (0 = no score)
    override fun getScoreList(): List<String> = IntRange(0, 10).map(Int::toString)

    override fun displayScore(track: DomainTrack): String = track.score.toInt().toString()

    override suspend fun update(track: Track, didReadChapter: Boolean): Track {
        if (track.status != COMPLETED && didReadChapter) {
            track.status = if (track.total_chapters > 0 && track.last_chapter_read.toLong() >= track.total_chapters) {
                COMPLETED
            } else {
                READING
            }
        }
        return api.updateLibManga(track)
    }

    override suspend fun bind(track: Track, hasReadChapters: Boolean): Track {
        val remoteTrack = api.findLibManga(track)
        return if (remoteTrack != null) {
            track.copyPersonalFrom(remoteTrack)
            update(track)
        } else {
            track.status = if (hasReadChapters) READING else PLAN_TO_READ
            track.score = 0.0
            api.updateLibManga(track)
        }
    }

    override suspend fun search(query: String): List<TrackSearch> {
        if (query.startsWith(SEARCH_ID_PREFIX)) {
            query.substringAfter(SEARCH_ID_PREFIX).trim().toLongOrNull()?.let { number ->
                return api.getMangaDetails(number)?.let { listOf(it) } ?: emptyList()
            }
        }
        return api.search(query)
    }

    override suspend fun refresh(track: Track): Track {
        val remoteTrack = api.findLibManga(track) ?: throw Exception("Could not find manga")
        track.copyPersonalFrom(remoteTrack)
        track.total_chapters = remoteTrack.total_chapters
        return track
    }

    override suspend fun delete(track: DomainTrack) {
        api.deleteLibManga(track)
    }

    override suspend fun login(username: String, password: String) = login(password)

    suspend fun login(code: String) {
        try {
            val token = api.getAccessToken(code)
            interceptor.setToken(token)
            val user = api.getCurrentUser()
            saveCredentials(user.id, token)
            saveDisplayUsername(user.username ?: user.id)
        } catch (e: Throwable) {
            logcat(LogPriority.ERROR, throwable = e) { "Failed to log in to Panelfall" }
            logout()
        }
    }

    override suspend fun updateUserConfig() {
        val user = api.getCurrentUser()
        saveDisplayUsername(user.username ?: user.id)
    }

    fun restoreToken(): String? = getPassword().takeIf { it.isNotBlank() }

    fun verifyOAuthState(state: String): Boolean = api.verifyOAuthState(state)

    override fun logout() {
        super.logout()
        interceptor.setToken(null)
    }
}
