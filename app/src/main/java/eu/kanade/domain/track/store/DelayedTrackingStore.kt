package eu.kanade.domain.track.store

import android.content.Context
import androidx.core.content.edit
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.track.model.TrackDate

@Inject
@SingleIn(AppScope::class)
class DelayedTrackingStore(context: Context) {

    /**
     * Preference file where queued tracking updates are stored.
     */
    private val preferences by lazy { context.getSharedPreferences("tracking_queue", Context.MODE_PRIVATE) }

    fun add(trackId: Long, lastChapterRead: Double, readDate: TrackDate) {
        val previousLastChapterRead = preferences.getFloat(trackId.toString(), 0f)
        if (lastChapterRead > previousLastChapterRead) {
            logcat(LogPriority.DEBUG) { "Queuing track item: $trackId, last chapter read: $lastChapterRead" }
            preferences.edit {
                putFloat(trackId.toString(), lastChapterRead.toFloat())
                if (!preferences.contains(firstReadKey(trackId))) {
                    putString(firstReadKey(trackId), readDate.toString())
                }
                putString(lastReadKey(trackId), readDate.toString())
            }
        }
    }

    fun remove(trackId: Long) {
        preferences.edit {
            remove(trackId.toString())
            remove(firstReadKey(trackId))
            remove(lastReadKey(trackId))
        }
    }

    fun getItems(): List<DelayedTrackingItem> {
        return preferences.all.mapNotNull {
            val trackId = it.key.toLongOrNull() ?: return@mapNotNull null
            DelayedTrackingItem(
                trackId = trackId,
                lastChapterRead = it.value.toString().toFloat(),
                firstReadDate = getDate(firstReadKey(trackId)),
                lastReadDate = getDate(lastReadKey(trackId)),
            )
        }
    }

    private fun getDate(key: String): TrackDate? {
        return preferences.getString(key, null)?.let { TrackDate.parse(it) }
    }

    private fun firstReadKey(trackId: Long) = "${trackId}_first_read"

    private fun lastReadKey(trackId: Long) = "${trackId}_last_read"

    // Items from older versions have no dates
    data class DelayedTrackingItem(
        val trackId: Long,
        val lastChapterRead: Float,
        val firstReadDate: TrackDate?,
        val lastReadDate: TrackDate?,
    )
}
