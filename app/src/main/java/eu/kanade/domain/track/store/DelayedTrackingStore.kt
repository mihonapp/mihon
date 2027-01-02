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

    fun add(trackId: Long, lastVolumeRead: Double, lastChapterRead: Double, readDate: TrackDate) {
        val previousLastVolumeRead = getDouble(lastVolumeKey(trackId))
        val previousLastChapterRead = getDouble(trackId.toString())
        if (lastVolumeRead > previousLastVolumeRead || lastChapterRead > previousLastChapterRead) {
            logcat(LogPriority.DEBUG) {
                "Queuing track item: $trackId, last volume read: $lastVolumeRead, last chapter read: $lastChapterRead"
            }
            preferences.edit {
                putString(lastVolumeKey(trackId), maxOf(lastVolumeRead, previousLastVolumeRead).toString())
                putString(trackId.toString(), maxOf(lastChapterRead, previousLastChapterRead).toString())
                if (!preferences.contains(firstReadKey(trackId))) {
                    putString(firstReadKey(trackId), readDate.toString())
                }
                putString(lastReadKey(trackId), readDate.toString())
            }
        }
    }

    fun remove(trackId: Long) {
        preferences.edit {
            remove(lastVolumeKey(trackId))
            remove(trackId.toString())
            remove(firstReadKey(trackId))
            remove(lastReadKey(trackId))
        }
    }

    fun getItems(): List<DelayedTrackingItem> {
        val all = preferences.all
        return all.mapNotNull {
            val trackId = it.key.toLongOrNull() ?: return@mapNotNull null
            DelayedTrackingItem(
                trackId = trackId,
                lastVolumeRead = all[lastVolumeKey(trackId)]?.toString()?.toDoubleOrNull() ?: 0.0,
                lastChapterRead = it.value?.toString()?.toDoubleOrNull() ?: 0.0,
                firstReadDate = getDate(firstReadKey(trackId)),
                lastReadDate = getDate(lastReadKey(trackId)),
            )
        }
    }

    private fun getDouble(key: String): Double {
        return preferences.all[key]?.toString()?.toDoubleOrNull() ?: 0.0
    }

    private fun getDate(key: String): TrackDate? {
        return preferences.getString(key, null)?.let { TrackDate.parse(it) }
    }

    private fun lastVolumeKey(trackId: Long) = "${trackId}_last_volume"

    private fun firstReadKey(trackId: Long) = "${trackId}_first_read"

    private fun lastReadKey(trackId: Long) = "${trackId}_last_read"

    data class DelayedTrackingItem(
        val trackId: Long,
        val lastVolumeRead: Double,
        val lastChapterRead: Double,
        val firstReadDate: TrackDate?,
        val lastReadDate: TrackDate?,
    )
}
